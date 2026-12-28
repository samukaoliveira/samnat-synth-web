package br.com.samnat.synth;

import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class Instruments {
    public String icon(String category) {
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "piano", "pianos" -> "pianos";
            case "electric pianos", "pianos elétricos" -> "eps";
            case "organs", "órgãos" -> "organs";
            case "strings", "cordas" -> "strings";
            case "pads" -> "pads";
            case "synths", "leads" -> "leads";
            case "bass", "baixos" -> "bass";
            case "guitars", "guitarras" -> "guitars";
            case "keys & bells", "teclas" -> "bells";
            case "brass", "metais" -> "brass";
            case "drums", "percussão" -> "drums";
            case "winds", "flutes", "sopros" -> "flute";
            case "world" -> "world";
            case "fx" -> "fx";
            default -> "note";
        };
    }
}
