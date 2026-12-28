package br.com.samnat.synth;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

import org.springframework.web.multipart.MultipartFile;

final class Sf2Validator {
    private Sf2Validator() {}

    static boolean valid(MultipartFile file) throws IOException {
        var name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".sf2") || file.getSize() < 24) {
            return false;
        }
        try (var input = file.getInputStream()) {
            var header = ByteBuffer.wrap(input.readNBytes(24));
            if (header.remaining() < 24) return false;
            // RIFF, tamanho little-endian, sfbk e primeira lista INFO.
            return header.getInt(0) == 0x52494646 && header.getInt(8) == 0x7366626b
                    && header.getInt(12) == 0x4c495354 && header.getInt(20) == 0x494e464f
                    && Integer.toUnsignedLong(header.order(ByteOrder.LITTLE_ENDIAN).getInt(4)) + 8 == file.getSize();
        }
    }
}
