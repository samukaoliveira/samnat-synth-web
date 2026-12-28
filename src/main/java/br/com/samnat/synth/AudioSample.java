package br.com.samnat.synth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

record AudioSample(MultipartFile upload, String format) {
    static final long MAX_BYTES = 5L * 1024 * 1024;

    static AudioSample parse(MultipartFile upload) throws IOException {
        if (upload.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("A amostra de áudio pode ter até 5 MB.");
        }
        String ext = StringUtils.getFilenameExtension(upload.getOriginalFilename());
        String format = ext == null ? "" : ext.toLowerCase(Locale.ROOT);
        try (var stream = upload.getInputStream()) {
            byte[] header = stream.readNBytes(64);
            String signature = new String(header, StandardCharsets.ISO_8859_1);
            boolean valid = header.length >= 12 && switch (format) {
                case "mp3" -> signature.startsWith("ID3") || (header[0] == (byte) 0xff && (header[1] & 0xe6) == 0xe2);
                case "wav" -> signature.startsWith("RIFF") && signature.startsWith("WAVE", 8);
                case "ogg" -> signature.startsWith("OggS") &&
                        (signature.contains("vorbis") || signature.contains("OpusHead"));
                case "m4a" -> signature.startsWith("ftyp", 4) &&
                        (signature.contains("M4A ") || signature.contains("mp42") || signature.contains("isom"));
                default -> false;
            };
            if (!valid) {
                throw new IllegalArgumentException("Escolha uma amostra de áudio válida em MP3, WAV, OGG ou M4A.");
            }
        }
        return new AudioSample(upload, format);
    }
}
