/*
 * Funções usadas pelas duas telas: chamar a API e formatar dados para exibição.
 */

/** Erro com uma mensagem pronta para mostrar ao usuário e o status HTTP (0 = sem conexão). */
export class ErroDaApi extends Error {
  constructor(mensagem, status) {
    super(mensagem);
    this.status = status;
  }
}

const CHAVE_DO_VISITANTE = 'visitante';

/**
 * Código aleatório deste navegador, criado na primeira visita. Substitui o login: o back-end usa
 * este código para devolver só os documentos que saíram daqui.
 */
const visitante = lerOuCriarVisitante();

function lerOuCriarVisitante() {
  try {
    const salvo = localStorage.getItem(CHAVE_DO_VISITANTE);
    if (salvo) {
      return salvo;
    }
    const novo = crypto.randomUUID();
    localStorage.setItem(CHAVE_DO_VISITANTE, novo);
    return novo;
  } catch {
    // Navegador que bloqueia o armazenamento: o código vale só até sair da página.
    return crypto.randomUUID();
  }
}

/**
 * Faz a requisição e devolve o JSON da resposta (ou null quando não há corpo).
 * Em caso de erro, usa a mensagem "detail" que o back-end manda no formato Problem Details,
 * que já vem em português e explica o que fazer.
 */
export async function chamarApi(caminho, opcoes = {}) {
  let resposta;
  try {
    resposta = await fetch(caminho, {
      ...opcoes,
      headers: { ...opcoes.headers, 'X-Visitante': visitante },
    });
  } catch {
    throw new ErroDaApi('Sem conexão com o servidor. Confira a internet e tente de novo.', 0);
  }

  const corpo = await lerJson(resposta);
  if (!resposta.ok) {
    throw new ErroDaApi(corpo?.detail ?? mensagemPadrao(resposta.status), resposta.status);
  }
  return corpo;
}

async function lerJson(resposta) {
  const texto = await resposta.text();
  if (!texto) {
    return null;
  }
  try {
    return JSON.parse(texto);
  } catch {
    return null;
  }
}

function mensagemPadrao(status) {
  if (status === 413) return 'O arquivo é grande demais.';
  if (status >= 500) return 'O servidor teve um problema. Tente novamente em instantes.';
  return 'Não foi possível concluir. Tente novamente.';
}

/** Nomes amigáveis dos tipos de documento (o back-end manda CONVENCAO, REGIMENTO, ATA). */
export const TIPOS = {
  CONVENCAO: 'Convenção',
  REGIMENTO: 'Regimento interno',
  ATA: 'Ata de assembleia',
};

/** "2024-03-10" vira "10/03/2024". Sem usar Date, para não sofrer com fuso horário. */
export function formatarData(dataIso) {
  if (!dataIso) {
    return '';
  }
  const [ano, mes, dia] = dataIso.split('-');
  return `${dia}/${mes}/${ano}`;
}

export function descreverPaginas(inicial, final) {
  return inicial === final ? `pág. ${inicial}` : `págs. ${inicial}–${final}`;
}

/** Respeita quem pediu menos movimento nas configurações do sistema. */
export function preferirMenosMovimento() {
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}
