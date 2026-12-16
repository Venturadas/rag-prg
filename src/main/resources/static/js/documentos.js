/*
 * Tela Documentos: lista pública dos documentos e, para o síndico, envio e exclusão.
 *
 * Login: guardamos "usuário:senha" (no formato do cabeçalho HTTP Basic) no sessionStorage, que é
 * apagado quando a aba fecha. Toda chamada de administração manda esse cabeçalho; o back-end
 * confere a senha a cada requisição (não existe sessão no servidor).
 */
import { chamarApi, formatarData, TIPOS } from './comum.js';

const CHAVE_DA_CREDENCIAL = 'credencialDoSindico';
const CHAVE_DO_USUARIO = 'usuarioSindico';
const TAMANHO_MAXIMO_DO_PDF = 20 * 1024 * 1024;

const lista = document.querySelector('#lista-documentos');
const listaVazia = document.querySelector('#lista-vazia');
const statusLista = document.querySelector('#status-lista');
const modeloDocumento = document.querySelector('#modelo-documento');

const blocoEntrar = document.querySelector('#bloco-entrar');
const formEntrar = document.querySelector('#form-entrar');
const statusEntrar = document.querySelector('#status-entrar');

const blocoEnvio = document.querySelector('#bloco-envio');
const formEnvio = document.querySelector('#form-envio');
const campoArquivo = document.querySelector('#campo-arquivo');
const areaArquivo = document.querySelector('#area-arquivo');
const nomeArquivo = document.querySelector('#nome-arquivo');
const campoData = document.querySelector('#campo-data');
const dicaData = document.querySelector('#dica-data');
const botaoEnviar = document.querySelector('#botao-enviar');
const statusEnvio = document.querySelector('#status-envio');

const dialogoApagar = document.querySelector('#dialogo-apagar');

let documentos = [];

// ===== Lista =====

async function carregarDocumentos() {
  try {
    documentos = await chamarApi('/api/documentos');
    mostrarStatus(statusLista, '');
  } catch (erro) {
    documentos = [];
    mostrarStatus(statusLista, erro.message, 'erro');
  }
  desenharLista();
}

function desenharLista() {
  const sindicoEntrou = Boolean(credencial());
  lista.replaceChildren(...documentos.map((documento) => criarItem(documento, sindicoEntrou)));
  lista.hidden = documentos.length === 0;
  listaVazia.hidden = documentos.length > 0;
}

function criarItem(documento, sindicoEntrou) {
  const item = modeloDocumento.content.firstElementChild.cloneNode(true);
  item.querySelector('.indice__titulo').textContent = documento.titulo;
  item.querySelector('.indice__paginas').textContent =
    documento.paginas === 1 ? '1 página' : `${documento.paginas} páginas`;

  const partes = [TIPOS[documento.tipo]];
  if (documento.dataDocumento) {
    partes[0] += ` de ${formatarData(documento.dataDocumento)}`;
  }
  partes.push(`${documento.quantidadeTrechos} trechos`);
  partes.push(`enviado em ${new Date(documento.enviadoEm).toLocaleDateString('pt-BR')}`);
  item.querySelector('.indice__detalhes').textContent = `${partes.join(', ')}.`;

  const botaoApagar = item.querySelector('.botao--perigo');
  botaoApagar.hidden = !sindicoEntrou;
  botaoApagar.setAttribute('aria-label', `Apagar ${documento.titulo}`);
  botaoApagar.addEventListener('click', () => confirmarExclusao(documento));
  return item;
}

// ===== Entrada do síndico =====

function credencial() {
  return sessionStorage.getItem(CHAVE_DA_CREDENCIAL);
}

/** Monta o valor do cabeçalho "Authorization: Basic ..." aceitando acentos na senha. */
function montarCredencial(usuario, senha) {
  const bytes = new TextEncoder().encode(`${usuario}:${senha}`);
  return `Basic ${btoa(String.fromCharCode(...bytes))}`;
}

formEntrar.addEventListener('submit', async (evento) => {
  evento.preventDefault();
  const dados = new FormData(formEntrar);
  const usuario = dados.get('usuario').trim();
  const valorDaCredencial = montarCredencial(usuario, dados.get('senha'));

  mostrarStatus(statusEntrar, '');
  try {
    await chamarApi('/api/admin/acesso', { headers: { Authorization: valorDaCredencial } });
  } catch (erro) {
    mostrarStatus(statusEntrar, erro.status === 401 ? 'Usuário ou senha incorretos.' : erro.message, 'erro');
    return;
  }
  sessionStorage.setItem(CHAVE_DA_CREDENCIAL, valorDaCredencial);
  sessionStorage.setItem(CHAVE_DO_USUARIO, usuario);
  formEntrar.reset();
  atualizarAreaDoSindico();
});

document.querySelector('#botao-sair').addEventListener('click', sair);

function sair() {
  sessionStorage.removeItem(CHAVE_DA_CREDENCIAL);
  sessionStorage.removeItem(CHAVE_DO_USUARIO);
  atualizarAreaDoSindico();
}

function atualizarAreaDoSindico() {
  const entrou = Boolean(credencial());
  blocoEntrar.hidden = entrou;
  blocoEnvio.hidden = !entrou;
  document.querySelector('#nome-sindico').textContent = sessionStorage.getItem(CHAVE_DO_USUARIO) ?? '';
  desenharLista(); // mostra ou esconde os botões "Apagar"
}

// ===== Envio =====

campoArquivo.addEventListener('change', mostrarArquivoEscolhido);

// Arrastar e soltar: o arquivo solto vai para o mesmo campo do "escolher arquivo".
areaArquivo.addEventListener('dragover', (evento) => {
  evento.preventDefault();
  areaArquivo.classList.add('arquivo--arrastando');
});
areaArquivo.addEventListener('dragleave', () => areaArquivo.classList.remove('arquivo--arrastando'));
areaArquivo.addEventListener('drop', (evento) => {
  evento.preventDefault();
  areaArquivo.classList.remove('arquivo--arrastando');
  if (evento.dataTransfer.files.length > 0) {
    campoArquivo.files = evento.dataTransfer.files;
    mostrarArquivoEscolhido();
  }
});

function mostrarArquivoEscolhido() {
  const arquivo = campoArquivo.files[0];
  nomeArquivo.textContent = arquivo ? arquivo.name : 'PDF com texto selecionável, até 20 MB';
}

formEnvio.addEventListener('change', (evento) => {
  if (evento.target.name === 'tipo') {
    ajustarCampoDeData(evento.target.value);
  }
});

// Para atas, a data é obrigatória: é ela que mostra se a ata mudou alguma regra mais antiga.
function ajustarCampoDeData(tipo) {
  const ehAta = tipo === 'ATA';
  campoData.required = ehAta;
  dicaData.textContent = ehAta ? 'Data da assembleia. Obrigatória para atas.' : 'Data da aprovação. Opcional.';
}

formEnvio.addEventListener('submit', async (evento) => {
  evento.preventDefault();
  const problema = validarEnvio();
  if (problema) {
    mostrarStatus(statusEnvio, problema, 'erro');
    return;
  }

  botaoEnviar.disabled = true;
  botaoEnviar.textContent = 'Enviando…';
  mostrarStatus(statusEnvio, 'Lendo o PDF e preparando os trechos. Isso pode levar alguns segundos.');
  try {
    const criado = await chamarApi('/api/documentos', {
      method: 'POST',
      headers: { Authorization: credencial() },
      body: new FormData(formEnvio), // o navegador monta o multipart com o arquivo
    });
    mostrarStatus(statusEnvio,
      `Pronto: “${criado.titulo}” foi enviado (${criado.paginas} páginas, ${criado.quantidadeTrechos} trechos).`,
      'sucesso');
    formEnvio.reset();
    mostrarArquivoEscolhido();
    ajustarCampoDeData(formEnvio.elements.tipo.value);
    await carregarDocumentos();
  } catch (erro) {
    tratarErroDeAdministracao(erro, statusEnvio);
  } finally {
    botaoEnviar.disabled = false;
    botaoEnviar.textContent = 'Enviar documento';
  }
});

/** Confere no navegador o que dá para conferir, para o síndico não esperar o upload à toa. */
function validarEnvio() {
  const arquivo = campoArquivo.files[0];
  if (!arquivo) {
    return 'Escolha o arquivo PDF.';
  }
  if (!arquivo.name.toLowerCase().endsWith('.pdf')) {
    return 'O arquivo precisa ser um PDF.';
  }
  if (arquivo.size > TAMANHO_MAXIMO_DO_PDF) {
    return 'O arquivo passa do limite de 20 MB.';
  }
  if (campoData.required && !campoData.value) {
    return 'Informe a data da assembleia.';
  }
  return null;
}

// ===== Exclusão =====

function confirmarExclusao(documento) {
  document.querySelector('#dialogo-apagar-titulo').textContent = `Apagar “${documento.titulo}”?`;
  dialogoApagar.returnValue = '';
  dialogoApagar.showModal();
  dialogoApagar.addEventListener('close', async () => {
    if (dialogoApagar.returnValue !== 'apagar') {
      return;
    }
    try {
      await chamarApi(`/api/documentos/${documento.id}`, {
        method: 'DELETE',
        headers: { Authorization: credencial() },
      });
      mostrarStatus(statusLista, `“${documento.titulo}” foi apagado.`, 'sucesso');
      await carregarDocumentos();
    } catch (erro) {
      tratarErroDeAdministracao(erro, statusLista);
    }
  }, { once: true });
}

/** Se a senha deixou de valer (trocada no servidor), volta para a tela de entrada. */
function tratarErroDeAdministracao(erro, elementoDeStatus) {
  if (erro.status === 401) {
    sair();
    mostrarStatus(statusEntrar, 'Sua senha não vale mais. Entre de novo.', 'erro');
    return;
  }
  mostrarStatus(elementoDeStatus, erro.message, 'erro');
}

function mostrarStatus(elemento, mensagem, tipo) {
  elemento.textContent = mensagem;
  elemento.classList.toggle('status--erro', tipo === 'erro');
  elemento.classList.toggle('status--sucesso', tipo === 'sucesso');
}

atualizarAreaDoSindico();
carregarDocumentos();
