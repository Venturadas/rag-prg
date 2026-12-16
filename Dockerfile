# Imagem para o deploy (Render ou qualquer serviço que rode Docker).
# Duas etapas: a primeira compila com Maven; a segunda leva só o Java e o .jar,
# deixando a imagem final menor e sem as ferramentas de build.

# ===== Etapa 1: compilação =====
FROM maven:3.9-eclipse-temurin-21 AS compilacao
WORKDIR /app

# Baixa as dependências antes de copiar o código: enquanto o pom.xml não mudar,
# o Docker reaproveita esta camada e o build fica bem mais rápido.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
# Os testes rodam no CI (precisam de Docker para o Testcontainers); aqui só empacotamos.
RUN mvn -B -q package -DskipTests

# ===== Etapa 2: execução =====
FROM eclipse-temurin:21-jre
WORKDIR /app

# Roda com um usuário sem privilégios: se alguém invadir o app, não ganha root no container.
RUN useradd --system --no-create-home aplicacao
COPY --from=compilacao /app/target/condominio-rag-*.jar app.jar
USER aplicacao

EXPOSE 8080
# Ajustes para caber com folga nos 512 MB do plano grátis do Render (medido: ~370 MB em uso):
# - MaxRAMPercentage=60: o heap usa até 60% da memória do container; o resto fica para metaspace,
#   threads e a própria JVM (os SDKs da Anthropic e da OpenAI carregam muitas classes).
# - UseSerialGC: o coletor mais simples e econômico, adequado a 1 CPU e pouca memória.
# - TieredStopAtLevel=1: só o compilador JIT rápido (C1); usa menos memória e sobe mais rápido.
# - Xss512k: pilha menor por thread.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Xss512k", "-jar", "app.jar"]
