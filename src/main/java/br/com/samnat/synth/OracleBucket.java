package br.com.samnat.synth;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

@Component
class OracleBucket {
    private final S3Client client;
    private final String bucket;

    OracleBucket(S3Client client, OracleConfig.Settings settings) {
        this.client = client;
        this.bucket = settings.bucket();
    }

    void upload(BucketFile file, MultipartFile upload) {
        // O SDK pode reabrir o arquivo temporário para assinar ou repetir o PUT.
        var body = RequestBody.fromContentProvider(() -> {
            try {
                return upload.getInputStream();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, upload.getSize(), file.contentType());
        client.putObject(request -> request.bucket(bucket).key(file.key()), body);
    }

    InputStream download(BucketFile file, String range) {
        return client.getObject(request -> request.bucket(bucket).key(file.key()).range(range));
    }

    void delete(BucketFile file) {
        client.deleteObject(request -> request.bucket(bucket).key(file.key()));
    }
}
