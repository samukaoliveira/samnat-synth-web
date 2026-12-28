const find = selector => document.querySelector(selector);
const simplify = text => text.toLocaleLowerCase('pt-BR').normalize('NFD').replace(/\p{M}/gu, '');
const number = new Intl.NumberFormat('pt-BR', {minimumFractionDigits: 1, maximumFractionDigits: 1});

function renderVote(form, result) {
  const { estrelas, votos, voto } = result;
  form.closest('article').dataset.stars = estrelas;
  form.querySelector('strong').textContent = number.format(estrelas);
  form.querySelector('small').textContent = `${votos} ${votos === 1 ? 'voto' : 'votos'} · Sua nota ${voto}`;
  form.querySelectorAll('button').forEach((button, index) => {
    button.setAttribute('aria-pressed', String(index + 1 === voto));
    button.style.setProperty('--fill', Math.min(100, Math.max(0, (estrelas - index) * 100)) + '%');
  });
}

function setupCatalog() {
  const list = find('#list');
  const items = [...list.querySelectorAll('article')];
  const categories = document.querySelectorAll('.category');
  const search = find('#search');
  const stars = find('#stars');
  const order = find('#order');
  let category = '';

  function refresh() {
    const term = simplify(search.value.trim());
    const sorted = [...items];
    if (order.value === 'rating') sorted.sort((a, b) => b.dataset.stars - a.dataset.stars);
    if (order.value === 'name') sorted.sort((a, b) =>
      a.querySelector('h3').textContent.localeCompare(b.querySelector('h3').textContent, 'pt-BR'));
    let count = 0;
    for (const item of sorted) {
      item.hidden = (category !== '' && item.dataset.category !== category)
        || Number(item.dataset.stars) < Number(stars.value)
        || !simplify(item.querySelector('.meta').textContent).includes(term);
      if (!item.hidden) count++;
      if (item.hidden) item.querySelector("audio")?.pause();
      list.append(item);
    }
    categories.forEach(button => button.setAttribute('aria-pressed', String(button.dataset.category === category)));
    find('#count').textContent = count === 1 ? '1 timbre' : count + ' timbres';
    find('#clear').hidden = !term && !category && stars.value === '0';
    find('#no-results').hidden = count > 0;
  }

  categories.forEach(button => button.addEventListener('click', () => {
    category = button.dataset.category;
    refresh();
  }));
  find('#clear').addEventListener('click', () => {
    search.value = '';
    category = '';
    stars.value = '0';
    refresh();
  });
  [search, stars, order].forEach(input => input.addEventListener('input', refresh));
  list.addEventListener('submit', async event => {
    event.preventDefault();
    const form = event.target;
    if (form.hasAttribute('aria-busy')) return;
    form.setAttribute('aria-busy', 'true');
    try {
      const body = new URLSearchParams(new FormData(form));
      body.set('estrelas', event.submitter.value);
      const response = await fetch(form.action, {method: 'POST', body});
      if (!response.ok) throw new Error();
      renderVote(form, await response.json());
      if (order.value === 'rating' || stars.value !== '0') refresh();
    } catch {
      form.querySelector('small').textContent = 'Voto não salvo. Recarregue a página.';
    } finally {
      form.removeAttribute('aria-busy');
    }
  });
  refresh();
}

if (find('#catalog')) setupCatalog();
find('#ask-delete')?.addEventListener('click', () => find('#confirm-delete').showModal());
find('#cancel-delete')?.addEventListener('click', () => find('#confirm-delete').close());
find('#editor')?.addEventListener('submit', event => {
  const button = event.submitter;
  button.disabled = true;
  button.textContent = 'Salvando…';
});

let playing;
document.addEventListener('play', event => {
  if (playing && playing !== event.target) playing.pause();
  playing = event.target;
}, true);

find('input[name="amostra"]')?.addEventListener('change', event => {
  const input = event.target;
  const invalid = input.files[0]?.size > 5 * 1024 * 1024;
  input.setCustomValidity(invalid ? 'A amostra de áudio pode ter até 5 MB.' : '');
  if (invalid) input.reportValidity();
  if (input.files.length && find('[name="removerAmostra"]')) find('[name="removerAmostra"]').checked = false;
});
find('[name="removerAmostra"]')?.addEventListener('change', event => {
  if (event.target.checked) {
    const input = find('input[name="amostra"]');
    input.value = '';
    input.setCustomValidity('');
  }
});
