# Assistente de documentos do condomínio (RAG)

O síndico envia a convenção, o regimento interno e as atas de assembleia em PDF. O morador
pergunta em linguagem natural, como "pode fazer obra no sábado?", e recebe a resposta com a
**fonte exata**: artigo, página e o trecho original do documento.

![Tela de pergunta com a resposta e o trecho citado](docs/telas/pergunta-desktop.png)

Stack: **Java 21, Spring Boot 4, Spring AI 2, PostgreSQL + pgvector (Supabase), Claude
(respostas) e OpenAI (embeddings)**. Front-end em HTML, CSS e JavaScript puros.

---

## Como funciona

```
ENVIO (síndico)
 PDF ──► LeitorPdf ──► DivisorJuridico ──► embeddings ──► pgvector (Supabase)
         texto por       um trecho por        vetores de
         página          artigo / item        1536 números

PERGUNTA (morador)
 pergunta ──► embedding ──► 6 trechos mais parecidos ──► Claude ──► resposta com [1] [2]
                             (busca por similaridade)                 │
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
| **A citação vem do banco, não da IA** | A IA só indica *qual* trecho usou ([1], [2]). O texto mostrado ao morador é o do documento, letra por letra, então não há como a citação ser inventada. |
| **Resposta sem fonte não é mostrada** | Se a IA não citar nenhum trecho válido, o sistema responde "não encontrei". Números de trecho inventados são descartados. |
| **Hierarquia e datas no prompt** | A convenção vale mais que o regimento, e uma ata recente pode mudar uma regra antiga. Cada trecho vai para a IA com tipo e data, e o prompt explica como resolver conflitos. |
| **Schema próprio (`condominio`) no Supabase** | O Supabase expõe o schema `public` numa API REST automática. Num schema próprio, as tabelas ficam fora dela. |
| **Banco versionado com Flyway** | A estrutura do banco está em `db/migration`, revisável e reproduzível; o Hibernate só valida (`ddl-auto: validate`). |
| **Documento e trechos na mesma transação** | Se a geração dos embeddings falhar no meio, nada fica gravado pela metade (há um teste para isso). |
| **Spring Security com HTTP Basic, sem sessão** | Só o síndico envia e apaga documentos. Para um único administrador é a solução mais simples que resolve. Há também Content-Security-Policy contra XSS. |
| **Limite de perguntas por minuto** | Cada pergunta custa dinheiro e o link é público. O limite impede que um script gaste o orçamento. |
| **Testes com pgvector de verdade** | O teste de integração sobe PostgreSQL + pgvector no Docker (Testcontainers), configurado igual ao Supabase, e só troca os modelos de IA por versões falsas. |

## Estrutura do código

```
src/main/java/br/com/condominio/rag/
├── controller/   recebe as requisições HTTP (sem regra de negócio)
├── service/      regras: LeitorPdf, DivisorJuridico, DocumentoService, PerguntaService
├── repository/   acesso ao banco com Spring Data JPA
├── model/        entidade Documento e objetos do domínio (PaginaPdf, Trecho)
├── dto/          formatos de entrada e saída da API (records)
├── config/       segurança, cliente de IA e configurações "rag.*"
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

Abra http://localhost:8080, entre em **Documentos** com usuário `sindico` e senha
`demonstracao`, e envie os PDFs de exemplo da pasta [`exemplos/`](exemplos) (conteúdo fictício).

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
| `RAG_ADMIN_SENHA` | Senha do síndico (mínimo 8 caracteres; o usuário é `sindico`) |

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

| Método | Caminho | Acesso | O que faz |
|---|---|---|---|
| `POST` | `/api/perguntas` | público | `{"pergunta": "..."}` → resposta, `encontrou` e citações |
| `GET` | `/api/documentos` | público | lista os documentos |
| `POST` | `/api/documentos` | síndico | envia um PDF (multipart: `arquivo`, `tipo`, `titulo`, `dataDocumento`) → 201 |
| `DELETE` | `/api/documentos/{id}` | síndico | apaga o documento e os trechos → 204 |
| `GET` | `/api/admin/acesso` | síndico | confere usuário e senha → 204 |

Os erros seguem o formato Problem Details:
`{"status": 422, "title": "Arquivo inválido", "detail": "O PDF está protegido por senha..."}`.

## Limitações conhecidas e próximos passos

- **PDF escaneado** (imagem sem texto) é recusado: falta OCR.
- **Um condomínio só.** Para uma administradora, o próximo passo é um `condominio_id` nos
  documentos e nos metadados dos trechos, filtrando a busca por ele.
- **Busca só por significado.** Uma busca híbrida (similaridade + busca textual do PostgreSQL)
  ajudaria em perguntas com números exatos, como "Art. 34".
- **O limite de perguntas é global.** Um abusador também bloqueia os outros por até um minuto;
  separar por usuário exigiria login.
- **Painel do síndico** com as perguntas mais feitas e as que ficaram sem resposta.
- **Avaliação automática**: um conjunto de perguntas reais com as respostas esperadas, para
  medir a qualidade a cada mudança no prompt ou no divisor.

As fontes Atkinson Hyperlegible Next e Besley são distribuídas sob a SIL Open Font License
(licenças em `src/main/resources/static/fonts`).
