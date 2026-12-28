package br.com.samnat.synth;

import java.util.List;
import java.util.ArrayList;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
class Catalog {
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final OracleBucket bucket;
    private final ObjectCleanup cleanup;

    Catalog(JdbcClient db, TransactionTemplate tx, OracleBucket bucket, ObjectCleanup cleanup) {
        this.db = db;
        this.tx = tx;
        this.bucket = bucket;
        this.cleanup = cleanup;
    }

    private static final String SELECT = """
            SELECT s.*, COALESCE(a.media, 0) AS estrelas, COALESCE(a.votos, 0) AS votos,
                   COALESCE(a.voto, 0) AS voto
            FROM soundfonts s LEFT JOIN (
                SELECT soundfont, AVG(estrelas) AS media, COUNT(*) AS votos,
                       MAX(CASE WHEN navegador = ? THEN estrelas END) AS voto
                FROM avaliacoes GROUP BY soundfont
            ) a ON s.id = a.soundfont
            """;
    static final UUID ANONYMOUS = new UUID(0, 0);

    List<SoundFont> list(UUID visitor) {
        return db.sql(SELECT + " ORDER BY s.criado_em DESC, s.id").param(visitor)
                .query(SoundFont.class).list();
    }

    List<String> categories() {
        return db.sql("SELECT DISTINCT categoria FROM soundfonts").query(String.class).list();
    }

    SoundFont vote(UUID id, UUID visitor, int stars) {
        if (stars < 1 || stars > 5 || ANONYMOUS.equals(visitor)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return tx.execute(status -> {
            // Serializa votos no mesmo timbre, inclusive duas abas do mesmo navegador.
            db.sql("SELECT id FROM soundfonts WHERE id = ? FOR UPDATE").param(id)
                    .query(UUID.class).optional().orElseThrow(Catalog::missing);
            int changed = db.sql("UPDATE avaliacoes SET estrelas = ? WHERE soundfont = ? AND navegador = ?")
                    .params(stars, id, visitor).update();
            if (changed == 0) {
                db.sql("INSERT INTO avaliacoes (soundfont, navegador, estrelas) VALUES (?, ?, ?)")
                        .params(id, visitor, stars).update();
            }
            return db.sql(SELECT + " WHERE s.id = ?").params(visitor, id).query(SoundFont.class).single();
        });
    }

    SoundFont get(UUID id) {
        return db.sql(SELECT + " WHERE s.id = ?").params(ANONYMOUS, id)
                .query(SoundFont.class).optional().orElseThrow(Catalog::missing);
    }

    SoundFont byFile(UUID file) {
        return db.sql(SELECT + " WHERE s.arquivo = ?").params(ANONYMOUS, file)
                .query(SoundFont.class).optional().orElseThrow(Catalog::missing);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static void checkVersion(boolean valid) {
        if (!valid) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    SoundFont bySample(UUID file, String format) {
        return db.sql(SELECT + " WHERE s.amostra = ? AND s.formato = ?").params(ANONYMOUS, file, format)
                .query(SoundFont.class).optional().orElseThrow(Catalog::missing);
    }

    void save(UUID id, SoundFontForm form, MultipartFile upload, AudioSample sample, boolean removeSample) {
        SoundFont old = id == null ? null : get(id);
        if (old != null) checkVersion(old.versao() == form.versao());
        boolean replace = upload != null && !upload.isEmpty();
        if (old == null && !replace) throw new IllegalArgumentException("Arquivo SF2 obrigatório");

        List<BucketFile> added = new ArrayList<>();
        List<BucketFile> retired = new ArrayList<>();
        UUID file = replace ? UUID.randomUUID() : old.arquivo();
        long bytes = replace ? upload.getSize() : old.bytes();
        BucketFile previous = old == null ? null : old.sampleFile();
        BucketFile audio = removeSample ? null : previous;
        Long audioBytes = audio == null ? null : old.amostraBytes();

        // Os envios não ocupam uma conexão do Neon. A publicação dos dois é atômica.
        if (replace) {
            added.add(stage(BucketFile.sf2(file), upload));
            if (old != null) retired.add(BucketFile.sf2(old.arquivo()));
        }
        if (sample != null) {
            audio = stage(new BucketFile(UUID.randomUUID(), sample.format()), sample.upload());
            audioBytes = sample.upload().getSize();
            added.add(audio);
        }
        if (previous != null && (removeSample || sample != null)) retired.add(previous);

        UUID audioId = audio == null ? null : audio.arquivo();
        String format = audio == null ? null : audio.formato();
        Long size = audioBytes;
        tx.executeWithoutResult(status -> {
            added.forEach(cleanup::publish);
            if (old == null) {
                db.sql("""
                        INSERT INTO soundfonts (id, nome, categoria, descricao, arquivo, bytes,
                                                amostra, formato, amostra_bytes)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """).params(UUID.randomUUID(), form.nome(), form.categoria(), form.descricao(),
                                file, bytes, audioId, format, size).update();
            } else {
                int changed = db.sql("""
                        UPDATE soundfonts SET nome = ?, categoria = ?, descricao = ?,
                            arquivo = ?, bytes = ?, amostra = ?, formato = ?, amostra_bytes = ?,
                            versao = versao + 1 WHERE id = ? AND versao = ?
                        """).params(form.nome(), form.categoria(), form.descricao(), file, bytes,
                                audioId, format, size, id, form.versao()).update();
                checkVersion(changed == 1);
            }
            retired.forEach(cleanup::retire);
        });
        retired.forEach(cleanup::remove);
    }

    private BucketFile stage(BucketFile file, MultipartFile upload) {
        cleanup.stage(file);
        bucket.upload(file, upload);
        return file;
    }

    void delete(UUID id, int version) {
        var old = get(id);
        List<BucketFile> retired = new ArrayList<>();
        retired.add(BucketFile.sf2(old.arquivo()));
        if (old.amostra() != null) retired.add(old.sampleFile());
        tx.executeWithoutResult(status -> {
            int deleted = db.sql("DELETE FROM soundfonts WHERE id = ? AND versao = ?")
                    .params(id, version).update();
            checkVersion(deleted == 1);
            retired.forEach(cleanup::retire);
        });
        retired.forEach(cleanup::remove);
    }
}
