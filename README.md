# SAMNAT Synth · Biblioteca de timbres

Servidor de SoundFonts em Java 25, Spring Boot, Thymeleaf e PostgreSQL. O catálogo usa o logotipo, as cores e as categorias do `sf2Player`. Os arquivos ficam em um bucket privado do Oracle Object Storage. O PostgreSQL armazena os metadados, os votos e a fila de limpeza.

## Executar

Use o JDK 25 e Maven 3.9 ou superior. O arquivo `.tool-versions` seleciona o OpenJDK 25 para quem usa asdf.

1. Copie `.env.example` para `.env` no diretório de execução e preencha as variáveis abaixo. Use uma linha por variável, sem aspas ou `export`. Variáveis do processo têm prioridade.
2. Execute `mvn clean verify` para rodar os testes e construir o JAR.
3. Execute `java -jar target/samnat-synth-web-1.0.0.jar` e abra [a biblioteca](http://localhost:8080/). Para desenvolvimento, também funciona `mvn spring-boot:run`.

| Variável | Valor |
| --- | --- |
| `DATABASE_URL` | URL JDBC do Neon começando com `jdbc:postgresql://`. Informe usuário e senha nos parâmetros `user` e `password`, como no exemplo do `.env.example`. Não cole aqui a URL de conexão no formato `postgresql://usuario:senha@host`. Codifique caracteres especiais do usuário e senha para URL. |
| `ORACLE_ENDPOINT` | Link da API S3, por exemplo `https://NAMESPACE.compat.objectstorage.sa-saopaulo-1.oraclecloud.com`. Informe o nome do bucket separadamente. |
| `ORACLE_REGION` | Região do bucket. O padrão é `sa-saopaulo-1`. |
| `ORACLE_BUCKET` | Nome do bucket. |
| `ORACLE_ACCESS_KEY`, `ORACLE_SECRET_KEY` | Par de chaves de cliente da Oracle (Customer Secret Key) com acesso de leitura, escrita e exclusão no prefixo `soundfonts/`. |
| `ADMIN_USERNAME`, `ADMIN_PASSWORD` | Credenciais do administrador. A aplicação exige os dois valores na inicialização. |
| `COOKIE_SECURE` | Use `true` quando o acesso externo for HTTPS. Em HTTP local, use `false`. |
| `PORT` | Porta HTTP. O padrão é `8080`. |

Use um banco ou esquema vazio dedicado ao catálogo. O Flyway aplica as migrações na inicialização. A conta do banco precisa criar tabelas. O perfil padrão já usa PostgreSQL. O H2 é exclusivo dos testes.

O cliente usa o protocolo S3 em modo *path-style*, como a configuração Oracle do `appML`. Uma URL pré-autenticada (PAR) não substitui o endpoint e as chaves, pois [a Oracle não permite excluir objetos por PAR](https://docs.oracle.com/en-us/iaas/Content/Object/Tasks/usingpreauthenticatedrequests.htm). Mantenha o `.env` fora do Git e restrinja a leitura ao usuário do serviço.

## Catálogo e administração

- O catálogo começa vazio. Entre pelo botão **Entrar** e escolha **Novo timbre**. Informe nome, categoria e características, por exemplo “Brilhante, versátil e aveludado”. A categoria aceita sugestões do synth e texto livre.
- O servidor verifica extensão, cabeçalho RIFF/sfbk, lista INFO e tamanho declarado. O limite é de 512 MB por arquivo. Reserve espaço temporário para os envios e configure o proxy para aceitar requisições multipart de até 518 MB.
- A amostra de áudio é opcional. Anexe um MP3, WAV, OGG (Vorbis ou Opus) ou M4A de até 5 MB. O catálogo só solicita o áudio ao tocar. A edição permite substituir ou remover apenas a amostra. O servidor atende requisições HTTP Range para avançar na reprodução.
- Em **Editar**, deixe o arquivo em branco para preservar o atual. A substituição gera uma nova URL e mantém os votos do timbre. A exclusão pede confirmação e remove os votos e o acesso ao download.
- O servidor tenta remover imediatamente os objetos substituídos ou excluídos após o commit no banco. Em caso de falha, a fila `sf2_limpeza` permite novas tentativas um minuto após a inicialização e a cada seis horas. Envios não publicados ficam elegíveis para limpeza depois de duas horas.
- Qualquer visitante pode baixar e avaliar. Clique em uma das cinco estrelas para votar ou alterar a nota. A média e a contagem são públicas. Cada timbre aceita um voto por identificador aleatório do cookie `samnat_voter`, válido por 365 dias. Outro navegador, uma janela privada ou a remoção do cookie permitem um novo voto.

## Integração com o synth

`GET /api/soundfonts` retorna um array com os campos `nome`, `arquivo` e `categoria` do tipo `SoundFontOpcao` do player, além de `id`, `descricao`, `estrelas` (média), `votos`, `bytes` e `amostra` (URL do áudio ou `null`). Sem votos, a média numérica é zero. A URL absoluta de `arquivo` serve o binário por streaming com `Content-Length`. As rotas públicas de leitura aceitam chamadas de outras origens. As chaves da Oracle ficam no servidor.

Se houver proxy reverso com HTTPS, encaminhe o host e o protocolo públicos. Use `SERVER_FORWARD_HEADERS_STRATEGY=framework` quando a aplicação só aceitar tráfego de um proxy confiável que substitua os cabeçalhos encaminhados. Isso permite gerar URLs de download com o endereço externo.

## Docker e CI

Após gerar o JAR, construa e rode a imagem localmente com o arquivo de configuração do servidor.

```sh
docker build -t samnat-timbres:local .
docker run --rm --env-file .env -p 8080:8080 samnat-timbres:local
```

O workflow `.github/workflows/ci.yml` segue o padrão de `contas-java`. Em pull requests, executa testes, empacota, tenta a análise do Sonar e constrói a imagem. Em pushes para `main` ou `master`, publica em `samukaoliveira/samnat-timbres` com a última tag alcançável do Git ou `latest` quando não há tag.

Configure `DOCKER_USERNAME`, `DOCKER_PASSWORD`, `SONAR_HOST_URL` e `SONAR_TOKEN` nos secrets do GitHub Actions. Confira a chave `samukaoliveira_samnat-synth-web` no `sonar-project.properties` com o projeto cadastrado no Sonar. O JaCoCo gera `target/site/jacoco/jacoco.xml` na fase `verify`. Temporariamente, só a etapa do Sonar usa `continue-on-error: true`.

Os testes com MockMvc usam H2 em memória e um bucket simulado. O CI dispensa as credenciais reais do Neon, do bucket e do admin.
