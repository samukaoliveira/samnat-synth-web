CREATE TABLE soundfonts (
    id UUID PRIMARY KEY,
    nome VARCHAR(120) NOT NULL,
    categoria VARCHAR(60) NOT NULL,
    descricao VARCHAR(300) NOT NULL,
    arquivo UUID UNIQUE NOT NULL,
    bytes BIGINT NOT NULL CHECK (bytes > 0),
    versao INTEGER NOT NULL DEFAULT 0,
    criado_em TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE avaliacoes (
    soundfont UUID NOT NULL REFERENCES soundfonts(id) ON DELETE CASCADE,
    navegador UUID NOT NULL,
    estrelas SMALLINT NOT NULL CHECK (estrelas BETWEEN 1 AND 5),
    PRIMARY KEY (soundfont, navegador)
);

-- Arquivos em trânsito ou removidos do catálogo. Uma publicação bem-sucedida
-- retira a nova chave desta fila na mesma transação que a torna pública.
CREATE TABLE sf2_limpeza (
    arquivo UUID PRIMARY KEY,
    limpar_apos TIMESTAMP WITH TIME ZONE NOT NULL,
    em_envio BOOLEAN NOT NULL
);
