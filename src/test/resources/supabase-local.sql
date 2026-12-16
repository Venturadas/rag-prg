-- Deixa o PostgreSQL do teste igual ao Supabase: pgvector instalado no schema "extensions"
-- e esse schema no caminho de busca do usuário. Assim o teste valida as migrações do jeito
-- que elas vão rodar em produção.
CREATE SCHEMA IF NOT EXISTS extensions;
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA extensions;
ALTER ROLE CURRENT_USER SET search_path = "$user", public, extensions;
