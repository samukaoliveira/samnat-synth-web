package br.com.samnat.synth;

import java.util.UUID;

record BucketFile(UUID arquivo, String formato) {
    static BucketFile sf2(UUID id) {
        return new BucketFile(id, "sf2");
    }

    String key() {
        return "soundfonts/" + arquivo + "." + formato;
    }

    String contentType() {
        return switch (formato) {
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            case "ogg" -> "audio/ogg";
            case "m4a" -> "audio/mp4";
            case "sf2" -> "application/octet-stream";
            default -> throw new IllegalArgumentException("Formato inválido");
        };
    }
}
