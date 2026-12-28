package br.com.samnat.synth;

import java.util.Locale;
import java.util.UUID;

public record SoundFont(UUID id, String nome, String categoria, String descricao, double estrelas, long votos, int voto,
                        UUID arquivo, long bytes, int versao, UUID amostra, String formato, Long amostraBytes) {
    BucketFile sampleFile() {
        return amostra == null ? null : new BucketFile(amostra, formato);
    }

    public String samplePath() {
        return amostra == null ? null : "/amostras/" + amostra + "." + formato;
    }

    public String downloadPath() {
        return "/soundfonts/" + arquivo + ".sf2";
    }

    public double preenchimento(int estrela) {
        return Math.clamp((estrelas - estrela + 1) * 100, 0, 100);
    }

    public String media() {
        return String.format(Locale.forLanguageTag("pt-BR"), "%.1f", estrelas);
    }

    public String tamanho() {
        if (bytes < 1024) return bytes + " B";
        return String.format(Locale.forLanguageTag("pt-BR"), "%.1f %s",
                bytes < 1048576 ? bytes / 1024.0 : bytes / 1048576.0,
                bytes < 1048576 ? "KB" : "MB");
    }
}
