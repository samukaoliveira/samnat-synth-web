package br.com.samnat.synth;

import jakarta.validation.constraints.*;

public record SoundFontForm(
        @NotBlank @Size(max = 120) String nome,
        @NotBlank @Size(max = 60) String categoria,
        @NotBlank @Size(max = 300) String descricao,
        @NotNull @PositiveOrZero Integer versao) {

    public SoundFontForm {
        nome = nome == null ? "" : nome.strip();
        categoria = categoria == null ? "" : categoria.strip();
        descricao = descricao == null ? "" : descricao.strip();
    }

    static SoundFontForm from(SoundFont sf) {
        return new SoundFontForm(sf.nome(), sf.categoria(), sf.descricao(), sf.versao());
    }
}
