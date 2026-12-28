package br.com.samnat.synth;

import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class ObjectCleanup {
    private static final Logger log = LoggerFactory.getLogger(ObjectCleanup.class);
    private final JdbcClient db;
    private final OracleBucket bucket;

    ObjectCleanup(JdbcClient db, OracleBucket bucket) {
        this.db = db;
        this.bucket = bucket;
    }

    void stage(BucketFile file) {
        db.sql("INSERT INTO sf2_limpeza (arquivo, formato, limpar_apos, em_envio) VALUES (?, ?, ?, true)")
                .params(file.arquivo(), file.formato(), OffsetDateTime.now().plusHours(2)).update();
    }

    void publish(BucketFile file) {
        if (db.sql("DELETE FROM sf2_limpeza WHERE arquivo = ? AND em_envio").param(file.arquivo()).update() != 1) {
            throw new IllegalStateException("Envio expirado");
        }
    }

    void retire(BucketFile file) {
        db.sql("INSERT INTO sf2_limpeza (arquivo, formato, limpar_apos, em_envio) VALUES (?, ?, CURRENT_TIMESTAMP, false)")
                .params(file.arquivo(), file.formato()).update();
    }

    void remove(BucketFile file) {
        try {
            bucket.delete(file);
            db.sql("DELETE FROM sf2_limpeza WHERE arquivo = ?").param(file.arquivo()).update();
        } catch (RuntimeException e) {
            log.warn("Limpeza pendente de {} ({})", file, e.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "PT6H", initialDelayString = "PT1M")
    void retry() {
        // Impede que um envio abandonado seja publicado durante a exclusão.
        db.sql("UPDATE sf2_limpeza SET em_envio = false WHERE em_envio AND limpar_apos <= CURRENT_TIMESTAMP").update();
        db.sql("SELECT arquivo, formato FROM sf2_limpeza WHERE NOT em_envio")
                .query(BucketFile.class).list().forEach(this::remove);
    }
}
