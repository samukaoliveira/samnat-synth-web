package br.com.samnat.synth;

import java.io.ByteArrayInputStream;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import software.amazon.awssdk.services.s3.model.S3Exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:catalog;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        "synth.admin.username=test-admin", "synth.admin.password=test-pass",
        "synth.oracle.endpoint=http://localhost:9010", "synth.oracle.bucket=test",
        "synth.oracle.access-key=test", "synth.oracle.secret-key=test"
})
@AutoConfigureMockMvc
class CatalogTest {
    private static final byte[] HEADER = "RIFF\020\0\0\0sfbkLIST\4\0\0\0INFO".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    @Autowired MockMvc mvc;
    @Autowired Catalog catalog;
    @Autowired JdbcClient db;
    @Autowired ObjectCleanup cleanup;
    @MockitoBean OracleBucket bucket;

    @BeforeEach
    void resetCatalog() {
        db.sql("DELETE FROM soundfonts").update();
        db.sql("DELETE FROM sf2_limpeza").update();
    }

    private MockMultipartHttpServletRequestBuilder editor(String path) {
        var req = multipart(path);
        req.param("nome", "Grand Piano").param("categoria", "Pianos")
                .param("descricao", "Brilhante, versátil e aveludado.").param("versao", "0")
                .with(user("admin").roles("ADMIN")).with(csrf());
        return req;
    }

    private SoundFont create() throws Exception {
        mvc.perform(editor("/admin/novo").file(sf2())).andExpect(redirectedUrl("/"));
        return catalog.list(Catalog.ANONYMOUS).getFirst();
    }

    private MockMultipartFile sf2() {
        return new MockMultipartFile("arquivo", "piano.SF2", "application/octet-stream", HEADER);
    }

    @Test
    void accessAndValidation() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(content().string(containsString("vazia")));
        mvc.perform(get("/login")).andExpect(status().isOk());
        mvc.perform(formLogin().user("test-admin").password("test-pass")).andExpect(authenticated());
        mvc.perform(get("/admin/novo")).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(post("/admin/novo").with(csrf())).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(post("/admin/novo").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/novo").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        mvc.perform(editor("/admin/novo").file(new MockMultipartFile("arquivo","x.sf2",null,new byte[50])))
                .andExpect(model().attributeHasErrors("form"));
        mvc.perform(editor("/admin/novo").file(new MockMultipartFile("arquivo","x.txt",null,HEADER)))
                .andExpect(model().attributeHasErrors("form"));
        mvc.perform(editor("/admin/novo")).andExpect(model().attributeHasErrors("form"));
        verifyNoInteractions(bucket);
    }

    @Test
    void publishDownloadEditAndRemove() throws Exception {
        var sf = create();
        verify(bucket).upload(eq(BucketFile.sf2(sf.arquivo())), any());
        mvc.perform(get("/").with(user("admin").roles("ADMIN")))
                .andExpect(content().string(containsString("Grand Piano")));
        mvc.perform(get("/api/soundfonts").header("Origin", "https://player.example"))
                .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                .andExpect(jsonPath("$[0].arquivo").value("http://localhost" + sf.downloadPath()))
                .andExpect(jsonPath("$[0].votos").value(0));
        when(bucket.download(BucketFile.sf2(sf.arquivo()), null)).thenReturn(new ByteArrayInputStream(HEADER));
        mvc.perform(get(sf.downloadPath())).andExpect(content().bytes(HEADER))
                .andExpect(header().longValue("Content-Length", HEADER.length));
        String edit = "/admin/" + sf.id() + "/editar";
        mvc.perform(get(edit).with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        mvc.perform(editor(edit)).andExpect(redirectedUrl("/"));
        assertThat(catalog.get(sf.id()).arquivo()).isEqualTo(sf.arquivo());
        mvc.perform(editor(edit)).andExpect(status().isConflict());
        catalog.save(sf.id(), new SoundFontForm("Rhodes", "Electric Pianos", "Suave", 1), sf2(), null, false);
        verify(bucket).delete(BucketFile.sf2(sf.arquivo()));
        var updated = catalog.get(sf.id());
        assertThat(updated.nome()).isEqualTo("Rhodes");
        assertThat(updated.arquivo()).isNotEqualTo(sf.arquivo());
        mvc.perform(get(sf.downloadPath())).andExpect(status().isNotFound());
        mvc.perform(post("/admin/" + sf.id() + "/excluir").param("versao","2")
                .with(user("admin").roles("ADMIN")).with(csrf())).andExpect(redirectedUrl("/"));
        verify(bucket).delete(BucketFile.sf2(updated.arquivo()));
        assertThat(catalog.list(Catalog.ANONYMOUS)).isEmpty();
    }

    @Test
    void anonymousVotesAreEditableAndAveraged() throws Exception {
        var sf = create();
        String path = "/soundfonts/" + sf.id() + "/avaliar";
        Cookie visitor = mvc.perform(get("/")).andReturn().getResponse().getCookie("samnat_voter");
        assertThat(visitor).isNotNull();
        mvc.perform(post(path).param("estrelas","5").cookie(visitor)).andExpect(status().isForbidden());
        mvc.perform(post(path).with(csrf()).param("estrelas","1")).andExpect(status().isBadRequest());
        mvc.perform(post(path).with(csrf()).cookie(visitor).param("estrelas","6")).andExpect(status().isBadRequest());
        mvc.perform(post(path).with(csrf()).cookie(visitor).param("estrelas","1"))
                .andExpect(jsonPath("$.votos").value(1));
        mvc.perform(post(path).with(csrf()).cookie(visitor).param("estrelas","5"))
                .andExpect(jsonPath("$.estrelas").value(5)).andExpect(jsonPath("$.votos").value(1));
        Cookie other = new Cookie("samnat_voter", UUID.randomUUID().toString());
        mvc.perform(post(path).with(csrf()).cookie(other).param("estrelas","2"))
                .andExpect(jsonPath("$.estrelas").value(3.5)).andExpect(jsonPath("$.votos").value(2));
        mvc.perform(get("/").cookie(visitor)).andExpect(content().string(containsString("Sua nota 5")));
        mvc.perform(get("/").cookie(other)).andExpect(content().string(containsString("Sua nota 2")));
        catalog.delete(sf.id(), 0);
        assertThat(db.sql("SELECT COUNT(*) FROM avaliacoes").query(Long.class).single()).isZero();
    }

    @Test
    void failedUploadPreservesExistingFileAndCleanupRetries() throws Exception {
        var sf = create();
        var offline = S3Exception.builder().statusCode(503).build();
        doThrow(offline).when(bucket).upload(any(), any());
        mvc.perform(editor("/admin/" + sf.id() + "/editar").file(sf2()))
                .andExpect(model().attributeHasErrors("form"));
        assertThat(catalog.get(sf.id())).isEqualTo(sf);
        doThrow(offline).doNothing().when(bucket).delete(BucketFile.sf2(sf.arquivo()));
        catalog.delete(sf.id(), 0);
        cleanup.retry();
        verify(bucket, times(2)).delete(BucketFile.sf2(sf.arquivo()));
        db.sql("UPDATE sf2_limpeza SET limpar_apos = CURRENT_TIMESTAMP").update();
        cleanup.retry();
        assertThat(db.sql("SELECT COUNT(*) FROM sf2_limpeza").query(Long.class).single()).isZero();
    }

    private MockMultipartFile wav(int length) {
        byte[] content = new byte[length];
        var header = "RIFF0000WAVE".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, content, 0, header.length);
        return new MockMultipartFile("amostra", "nota.wav", "audio/wav", content);
    }

    @Test
    void sampleIsOptionalAndSupportsPlaybackReplacementAndRemoval() throws Exception {
        int max = (int) AudioSample.MAX_BYTES;
        mvc.perform(editor("/admin/novo").file(sf2()).file(wav(max))).andExpect(redirectedUrl("/"));
        var sf = catalog.list(Catalog.ANONYMOUS).getFirst();
        assertThat(sf.amostraBytes()).isEqualTo(max);
        verify(bucket).upload(eq(sf.sampleFile()), any());
        mvc.perform(get("/")).andExpect(content().string(containsString(sf.samplePath())));
        mvc.perform(get("/api/soundfonts")).andExpect(jsonPath("$[0].amostra").value("http://localhost" + sf.samplePath()));
        mvc.perform(head(sf.samplePath())).andExpect(header().longValue("Content-Length", max));
        byte[] data = {0, 1, 2};
        when(bucket.download(sf.sampleFile(), "bytes=0-2")).thenReturn(new ByteArrayInputStream(data));
        mvc.perform(get(sf.samplePath()).header("Range","bytes=0-2"))
                .andExpect(status().isPartialContent()).andExpect(header().string("Content-Range","bytes 0-2/" + max))
                .andExpect(content().contentType("audio/wav")).andExpect(content().bytes(data));
        mvc.perform(get(sf.samplePath()).header("Range","bytes=9999999-"))
                .andExpect(status().isRequestedRangeNotSatisfiable());
        String edit = "/admin/" + sf.id() + "/editar";
        mvc.perform(get(edit).with(user("admin").roles("ADMIN")))
                .andExpect(content().string(containsString("Remover amostra atual")));
        mvc.perform(editor(edit).file(wav(44))).andExpect(redirectedUrl("/"));
        verify(bucket).delete(sf.sampleFile());
        var updated = catalog.get(sf.id());
        assertThat(updated.arquivo()).isEqualTo(sf.arquivo());
        assertThat(updated.amostra()).isNotEqualTo(sf.amostra());
        mvc.perform(multipart(edit).with(user("admin").roles("ADMIN")).with(csrf())
                .param("nome", sf.nome()).param("categoria", sf.categoria()).param("descricao", sf.descricao())
                .param("versao","1").param("removerAmostra","true")).andExpect(redirectedUrl("/"));
        verify(bucket).delete(updated.sampleFile());
        assertThat(catalog.get(sf.id()).amostra()).isNull();
        mvc.perform(get(updated.samplePath())).andExpect(status().isNotFound());
    }

    @Test
    void invalidOrOversizedSamplePreventsBothUploads() throws Exception {
        mvc.perform(editor("/admin/novo").file(sf2()).file(wav((int) AudioSample.MAX_BYTES + 1)))
                .andExpect(model().attributeHasErrors("form")).andExpect(content().string(containsString("5 MB")));
        mvc.perform(editor("/admin/novo").file(sf2())
                .file(new MockMultipartFile("amostra","fake.mp3","audio/mpeg", HEADER)))
                .andExpect(model().attributeHasErrors("form"));
        verifyNoInteractions(bucket);
        assertThat(catalog.list(Catalog.ANONYMOUS)).isEmpty();
    }
}
