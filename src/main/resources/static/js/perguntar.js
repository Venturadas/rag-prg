/*
 * Tela Perguntar: envia a pergunta, mostra a resposta e transforma os marcadores [1], [2]
 * em botões que levam ao trecho do documento (a "folha").
 *
 * Segurança: todo texto vindo da API entra na página com textContent, nunca com innerHTML.
 * Assim, mesmo que um documento tenha algo como <script>, aquilo aparece como texto e não roda.
 */
import { chamarApi, descreverPaginas, formatarData, preferirMenosMovimento, TIPOS } from './comum.js';

const formulario = document.querySelector('#form-pergunta');
const campo = document.querySelector('#campo-pergunta');
const botaoPerguntar = formulario.querySelector('button[type="submit"]');
const conversa = document.querySelector('#conversa');
const boasVindas = document.querySelector('#boas-vindas');
const sugestoes = document.querySelector('#sugestoes');
const semDocumentos = document.querySelector('#sem-documentos');
const comDocumentos = document.querySelector('#com-documentos');
const modeloTroca = document.querySelector('#modelo-troca');
const modeloFolha = document.querySelector('#modelo-folha');

/** Usado para criar ids únicos das folhas (cada resposta tem o seu "[1]"). */
let numeroDaTroca = 0;

/** Sem documento não há o que responder: a tela convida a enviar um antes de sugerir perguntas. */
async function mostrarDocumentosDisponiveis() {
  let documentos;
  try {
    documentos = await chamarApi('/api/documentos');
  } catch {
    return; // A tela continua útil sem este aviso; se o servidor falhar, a pergunta mostra o erro.
  }
  const temDocumentos = documentos.length > 0;
  semDocumentos.hidden = temDocumentos;
  comDocumentos.hidden = !temDocumentos;
  sugestoes.hidden = !temDocumentos;
  document.querySelector('#nomes-dos-documentos').textContent =
    documentos.map((documento) => documento.titulo).join(', ');
}

formulario.addEventListener('submit', (evento) => {
  evento.preventDefault();
  const pergunta = campo.value.trim();
  if (!pergunta) {
    campo.focus();
    return;
  }
  campo.value = '';
  ajustarAlturaDoCampo();
  perguntar(pergunta);
});

// Enter envia; Shift+Enter quebra a linha (como nos aplicativos de mensagem).
campo.addEventListener('keydown', (evento) => {
  if (evento.key === 'Enter' && !evento.shiftKey && !evento.isComposing) {
    evento.preventDefault();
    formulario.requestSubmit();
  }
});

campo.addEventListener('input', ajustarAlturaDoCampo);

document.querySelectorAll('[data-sugestao]').forEach((botao) => {
  botao.addEventListener('click', () => perguntar(botao.textContent.trim()));
});

async function perguntar(pergunta) {
  boasVindas.hidden = true;
  numeroDaTroca += 1;

  const troca = modeloTroca.content.firstElementChild.cloneNode(true);
  troca.querySelector('.pergunta').textContent = pergunta;
  const areaDaResposta = troca.querySelector('.resposta');
  mostrarCarregando(areaDaResposta);
  conversa.append(troca);
  troca.scrollIntoView({ behavior: preferirMenosMovimento() ? 'auto' : 'smooth', block: 'start' });

  botaoPerguntar.disabled = true;
  try {
    const resposta = await chamarApi('/api/perguntas', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pergunta }),
    });
    mostrarResposta(areaDaResposta, resposta, numeroDaTroca);
  } catch (erro) {
    mostrarErro(areaDaResposta, erro.message, () => {
      troca.remove();
      perguntar(pergunta);
    });
  } finally {
    botaoPerguntar.disabled = false;
    // No celular, focar o campo abriria o teclado por cima da resposta; só focamos com mouse.
    if (window.matchMedia('(pointer: fine)').matches) {
      campo.focus();
    }
  }
}

function mostrarCarregando(area) {
  const texto = document.createElement('p');
  texto.className = 'carregando';
  texto.textContent = 'Procurando nos documentos';
  area.replaceChildren(texto);
}

function mostrarResposta(area, resposta, troca) {
  const texto = document.createElement('p');
  texto.className = 'resposta__texto';
  area.replaceChildren(texto);

  if (!resposta.encontrou) {
    texto.textContent = resposta.resposta;
    const dica = document.createElement('p');
    dica.className = 'resposta__dica';
    dica.textContent = 'Tente perguntar com outras palavras. Se o assunto não estiver nos documentos, '
      + 'envie outro PDF na página Documentos.';
    area.append(dica);
    return;
  }

  const fontes = document.createElement('div');
  fontes.className = 'fontes';
  for (const citacao of resposta.citacoes) {
    fontes.append(criarFolha(citacao, troca));
  }
  preencherTextoComMarcadores(texto, resposta.resposta, resposta.citacoes, troca);
  area.append(fontes);
}

/**
 * Divide "Sim, até 12h [1]. Domingo não [2]." em pedaços de texto e marcadores.
 * Cada marcador vira um botão que leva à folha do trecho correspondente.
 */
function preencherTextoComMarcadores(elemento, texto, citacoes, troca) {
  const pedacos = texto.split(/(\[\d+\])/);
  for (const pedaco of pedacos) {
    const marcador = pedaco.match(/^\[(\d+)\]$/);
    if (!marcador) {
      elemento.append(pedaco);
      continue;
    }
    const citacao = citacoes.find((c) => c.numero === Number(marcador[1]));
    if (citacao) {
      elemento.append(criarMarcador(citacao, troca));
    }
  }
}

function criarMarcador(citacao, troca) {
  const botao = document.createElement('button');
  botao.type = 'button';
  botao.className = 'marcador';
  botao.textContent = citacao.numero;
  botao.setAttribute('aria-label', `Ver fonte ${citacao.numero}: ${descreverLocal(citacao)}`);
  botao.addEventListener('click', () => destacarFolha(idDaFolha(troca, citacao.numero)));
  return botao;
}

function criarFolha(citacao, troca) {
  const folha = modeloFolha.content.firstElementChild.cloneNode(true);
  folha.id = idDaFolha(troca, citacao.numero);
  folha.setAttribute('aria-label', `Fonte ${citacao.numero}: ${descreverLocal(citacao)}`);

  folha.querySelector('.folha__numero').textContent = citacao.numero;
  folha.querySelector('.folha__rotulo').textContent = descreverLocal(citacao);
  folha.querySelector('.folha__pagina').textContent = descreverPaginas(citacao.paginaInicial, citacao.paginaFinal);
  folha.querySelector('.folha__origem').textContent = descreverDocumento(citacao);

  const secao = folha.querySelector('.folha__secao');
  if (citacao.secao) {
    secao.textContent = citacao.secao;
  } else {
    secao.remove();
  }

  folha.querySelector('.folha__texto').textContent = citacao.trecho;
  return folha;
}

/** "Art. 34" ou, em atas (que não têm artigos), "Ata de 10/03/2024". */
function descreverLocal(citacao) {
  if (citacao.rotulo) {
    return citacao.rotulo;
  }
  if (citacao.tipo === 'ATA' && citacao.dataDocumento) {
    return `Ata de ${formatarData(citacao.dataDocumento)}`;
  }
  return citacao.documento;
}

/**
 * "Regimento Interno de 10/05/2019". O tipo só aparece quando o título não diz qual é:
 * "AGO de março" vira "AGO de março, ata de assembleia de 10/03/2024".
 */
function descreverDocumento(citacao) {
  const tipo = TIPOS[citacao.tipo];
  const primeiraPalavraDoTipo = semAcentos(tipo).split(' ')[0];
  const tituloJaDizOTipo = semAcentos(citacao.documento).split(/\s+/).includes(primeiraPalavraDoTipo);

  let descricao = tituloJaDizOTipo ? citacao.documento : `${citacao.documento}, ${tipo.toLowerCase()}`;
  if (citacao.dataDocumento) {
    descricao += ` de ${formatarData(citacao.dataDocumento)}`;
  }
  return descricao;
}

function semAcentos(texto) {
  return texto.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}

function idDaFolha(troca, numero) {
  return `fonte-${troca}-${numero}`;
}

function destacarFolha(id) {
  const folha = document.getElementById(id);
  if (!folha) {
    return;
  }
  folha.scrollIntoView({ behavior: preferirMenosMovimento() ? 'auto' : 'smooth', block: 'center' });
  folha.focus({ preventScroll: true });
  folha.classList.add('folha--destaque');
  setTimeout(() => folha.classList.remove('folha--destaque'), 1600);
}

function mostrarErro(area, mensagem, tentarDeNovo) {
  area.classList.add('resposta--erro');
  const texto = document.createElement('p');
  texto.className = 'resposta__texto';
  texto.textContent = mensagem;

  const botao = document.createElement('button');
  botao.type = 'button';
  botao.className = 'botao botao--secundario';
  botao.textContent = 'Tentar de novo';
  botao.addEventListener('click', tentarDeNovo);

  area.replaceChildren(texto, botao);
}

/** O campo cresce conforme o texto, até o limite definido no CSS (max-height). */
function ajustarAlturaDoCampo() {
  campo.style.height = 'auto';
  campo.style.height = `${campo.scrollHeight}px`;
}

mostrarDocumentosDisponiveis();
