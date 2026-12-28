ALTER TABLE soundfonts ADD COLUMN amostra UUID UNIQUE;
ALTER TABLE soundfonts ADD COLUMN formato VARCHAR(4);
ALTER TABLE soundfonts ADD COLUMN amostra_bytes BIGINT;
ALTER TABLE soundfonts ADD CONSTRAINT amostra_valida CHECK (
    (amostra IS NULL AND formato IS NULL AND amostra_bytes IS NULL) OR
    (amostra IS NOT NULL AND formato IS NOT NULL AND formato IN ('mp3', 'wav', 'ogg', 'm4a')
     AND amostra_bytes IS NOT NULL AND amostra_bytes BETWEEN 1 AND 5242880)
);

ALTER TABLE sf2_limpeza ADD COLUMN formato VARCHAR(4) NOT NULL DEFAULT 'sf2';
