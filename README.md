# Assistente de documentos do condomínio (RAG)

A pessoa envia a convenção, o regimento interno ou uma ata de assembleia em PDF, pergunta em
linguagem natural, como "pode fazer obra no sábado?", e recebe a resposta com a **fonte exata**:
artigo, página e o trecho original do documento. Não precisa de cadastro.

![Tela de pergunta com a resposta e o trecho citado](docs/telas/pergunta-desktop.png)

Stack: **Java 21, Spring Boot 4, Spring AI 2, PostgreSQL + pgvector (Supabase), Claude
(respostas) e OpenAI (embeddings)**. Front-end em HTML, CSS e JavaScript puros.

---

## Como funciona

```
ENVIO
 PDF ──► LeitorPdf ──► DivisorJuridico ──► embeddings ──► pgvector (Supabase)
         texto por       um trecho por        vetores de
         página          artigo / item        1536 números

PERGUNTA
 pergunta ──► embedding ──► 6 trechos mais parecidos ──► Claude ──► resposta com [1] [2]
                             (só nos seus documentos)                 │
                                                                      ▼
                                   citações = texto ORIGINAL dos trechos, lido do banco
```

1. **Ingestão:** o PDF é lido página por página. O `DivisorJuridico` corta o texto seguindo a
   estrutura do documento (cada artigo vira um trecho; nas atas, cada item da pauta) e cada
   trecho vira um vetor (embedding) gravado no pgvector, com metadados: documento, tipo, data,
   artigo, capítulo e páginas.
2. **Busca:** a pergunta também vira vetor, e o banco devolve os trechos de significado mais
   próximo. "Reforma" encontra o artigo sobre "obras", mesmo sem a palavra igual.
3. **Resposta:** só esses trechos, numerados, vão para o Claude, que responde citando os números.
   O back-end troca cada número pelo texto original do trecho, lido do banco.

## Decisões técnicas (e por quê)

| Decisão | Por quê |
|---|---|
| **Trechos por artigo, não por tamanho fixo** | Um corte cego parte o artigo ao meio, e a citação perde o sentido. O divisor reconhece `Art. 34`, `§ 1º`, `Parágrafo único`, capítulos e itens de pauta de atas, e ignora referências como "nos termos do Art. 1.336 do Código Civil". |
| **A citação vem do banco, não da IA** | A IA só indica *qual* trecho usou ([1], [2]). O texto mostrado na tela é o do documento, letra por letra, então não há como a citação ser inventada. |
| **Resposta sem fonte não é mostrada** | Se a IA não citar nenhum trecho válido, o sistema responde "não encontrei". Números de trecho inventados são descartados. |
| **Hierarquia e datas no prompt** | A convenção vale mais que o regimento, e uma ata recente pode mudar uma regra antiga. Cada trecho vai para a IA com tipo e data, e o prompt explica como resolver conflitos. |
| **Schema próprio (`condominio`) no Supabase** | O Supabase expõe o schema `public` numa API REST automática. Num schema próprio, as tabelas ficam fora dela. |
| **Banco versionado com Flyway** | A estrutura do banco está em `db/migration`, revisável e reproduzível; o Hibernate só valida (`ddl-auto: validate`). |
| **Documento e trechos na mesma transação** | Se a geração dos embeddings falhar no meio, nada fica gravado pela metade (há um teste para isso). |
| **Sem login, com um código por navegador** | Qualquer pessoa testa sem cadastro. O navegador cria um UUID aleatório e o manda no cabeçalho `X-Visitante`; o back-end só lista, consulta e apaga os documentos daquele código. Assim ninguém vê nem apaga o PDF de outra pessoa. |
| **Busca exata, sem índice HNSW** | O índice aproximado filtra o visitante só depois de escolher os vizinhos mais próximos e poderia deixar de fora os trechos de quem perguntou. No volume deste projeto, comparar tudo é rápido e sempre certo. |
| **Limite de perguntas e de envios** | Cada uso custa dinheiro e o site é aberto. O limite impede que um script gaste o orçamento. |
| **Testes com pgvector de verdade** | O teste de integração sobe PostgreSQL + pgvector no Docker (Testcontainers), configurado igual ao Supabase, e só troca os modelos de IA por versões falsas. |

## Estrutura do código

```
src/main/java/br/com/condominio/rag/
├── controller/   recebe as requisições HTTP (sem regra de negócio)
├── service/      regras: LeitorPdf, DivisorJuridico, DocumentoService, PerguntaService
├── repository/   acesso ao banco com Spring Data JPA
├── model/        entidade Documento e objetos do domínio (PaginaPdf, Trecho)
├── dto/          formatos de entrada e saída da API (records)
├── config/       cabeçalhos de segurança, cliente de IA e configurações "rag.*"
└── exception/    exceções e o tratador único de erros (Problem Details, RFC 9457)

src/main/resources/
├── application.yml
├── db/migration/          migrações do Flyway
├── prompts/sistema.txt    as regras que a IA segue
└── static/                as duas telas (Perguntar e Documentos)
```

## Como rodar

### 1. Modo demonstração (sem chaves de API)

Precisa só do Java 21 e do Docker aberto. Sobe o app com um PostgreSQL + pgvector temporário e
uma IA "de mentira", que só repete a primeira frase do trecho encontrado.

```bash
./mvnw spring-boot:test-run
```

Abra http://localhost:8080, entre em **Documentos** e envie os PDFs de exemplo da pasta [`exemplos/`](exemplos) (conteúdo fictício).

### 2. Com Supabase e IA de verdade

Defina as variáveis de ambiente (modelo em [`.env.example`](.env.example)):

| Variável | O que é |
|---|---|
| `SPRING_DATASOURCE_URL` | Endereço JDBC do **Session pooler** do Supabase (botão *Connect* no painel): `jdbc:postgresql://<host>:5432/postgres?sslmode=require` |
| `SPRING_DATASOURCE_USERNAME` | Usuário do pooler: `postgres.<id-do-projeto>` |
| `SPRING_DATASOURCE_PASSWORD` | Senha do banco |
| `ANTHROPIC_API_KEY` | Chave da API da Anthropic (console.anthropic.com) |
| `ANTHROPIC_MODEL` | Id do modelo Claude que vai responder ([lista de modelos](https://docs.anthropic.com/en/docs/about-claude/models)) |
| `OPENAI_API_KEY` | Chave da OpenAI, usada para os embeddings |

Depois rode:

```bash
./mvnw spring-boot:run
```

Na primeira execução, o Flyway cria o schema `condominio` e as tabelas. No IntelliJ, as
variáveis vão em *Run > Edit Configurations > Environment variables*.

> Prefere uma chave só? Defina também `SPRING_AI_MODEL_CHAT=openai` e `SPRING_AI_OPENAI_CHAT_MODEL`
> com um modelo da OpenAI: o código não muda, porque usa a abstração `ChatClient` do Spring AI.

### 3. Testes

```bash
./mvnw test
```

Roda os testes unitários e os da camada web (rápidos, sem Docker).

```bash
./mvnw verify
```

Roda também o teste de integração com pgvector (precisa do Docker). É o que o CI executa a cada push.

## Deploy no Render

1. No Render: **New > Web Service**, escolha este repositório e o runtime **Docker**
   (o `Dockerfile` já está pronto).
2. Cadastre as variáveis da tabela acima em **Environment**.
3. Em **Health Check Path**, use `/actuator/health`.

O plano gratuito tem 512 MB de memória; a JVM foi ajustada no `Dockerfile` e usa cerca de
370 MB. Nesse plano o serviço "dorme" após 15 minutos sem acesso e leva por volta de um minuto
para acordar, então abra o link um pouco antes de uma apresentação.

## API

| Método | Caminho | O que faz |
|---|---|---|
| `POST` | `/api/perguntas` | `{"pergunta": "..."}` → resposta, `encontrou` e citações |
| `GET` | `/api/documentos` | lista os documentos do visitante |
| `POST` | `/api/documentos` | envia um PDF (multipart: `arquivo`, `tipo`, `titulo`, `dataDocumento`) → 201 |
| `DELETE` | `/api/documentos/{id}` | apaga o documento e os trechos → 204 |

Todas as rotas pedem o cabeçalho `X-Visitante` com um UUID.

Os erros seguem o formato Problem Details:
`{"status": 422, "title": "Arquivo inválido", "detail": "O PDF está protegido por senha..."}`.

## Limitações conhecidas e próximos passos

- **PDF escaneado** (imagem sem texto) é recusado: falta OCR.
- **Os documentos ficam ligados ao navegador.** Limpar os dados do site ou trocar de aparelho
  faz perder o acesso a eles. Compartilhar com o prédio todo exigiria contas de usuário.
- **Busca só por significado.** Uma busca híbrida (similaridade + busca textual do PostgreSQL)
  ajudaria em perguntas com números exatos, como "Art. 34".
- **Os limites são globais.** Um abusador também bloqueia os outros por um tempo.
- **Avaliação automática**: um conjunto de perguntas reais com as respostas esperadas, para
  medir a qualidade a cada mudança no prompt ou no divisor.

As fontes Atkinson Hyperlegible Next e Besley são distribuídas sob a SIL Open Font License
(licenças em `src/main/resources/static/fonts`).
