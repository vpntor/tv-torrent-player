'use strict';
const messages = {
  en: {
    title: 'Search and downloads', placeholder: 'Title or torrent link', submit: 'Search on TV',
    hint: 'Type a title or dictate it using your keyboard microphone. To download, paste a magnet link or a direct .torrent file link.',
    download: 'Add to Downloads', linkHint: 'The player will download the whole torrent. Open Downloads on the TV to watch.',
    bookmark: 'Bookmark this page. Next time, open Search on the TV and connect to the same home network.',
    sent: 'Sent. Check the TV for results.', invalid: 'Enter a title of up to 200 characters.',
    badLink: 'Check the link. Use a magnet link with a BTIH hash or a direct .torrent file link.',
    expired: 'Scan the QR code on the TV again.',
    busy: 'Open Search on the TV and try again.', wait: 'Wait for the previous link to finish or reopen Search on the TV.',
    offline: 'Check your Wi-Fi and open Search on the TV. If the address changed, scan the QR code again.',
    preparing: 'The TV is getting the file list…', accepted: 'The TV accepted the link. Check Downloads on the TV for the result.',
    ADDED: 'Added. Open Downloads on the TV to watch.', EXISTS: 'Already in Downloads on the TV.',
    BUFFER: 'Space is limited. The TV will keep part of the video. Open Downloads to watch.',
    NO_METADATA: 'Could not get the file list. Check the link and whether anyone is seeding it.',
    NO_VIDEO: 'No playable video found.', BAD_FILE: 'Use a direct public .torrent file link or a magnet link.',
    SPACE: 'Not enough space. Free some space or change storage in TV settings.',
    USB: 'Reconnect the USB drive or change storage in TV settings.', LARGE: 'A file is too large for this drive.',
    FAILED: 'The download could not start. Check storage and the network on the TV.'
  },
  ru: {
    title: 'Поиск и загрузки', placeholder: 'Название или ссылка', submit: 'Найти на телевизоре',
    hint: 'Введите название или продиктуйте его через микрофон клавиатуры. Для скачивания вставьте magnet-ссылку или прямую ссылку на файл .torrent.',
    download: 'Добавить в загрузки', linkHint: 'Плеер скачает всю раздачу. Для просмотра откройте «Загрузки» на телевизоре.',
    bookmark: 'Сохраните страницу в закладках. В следующий раз откройте «Поиск» на телевизоре и подключитесь к той же домашней сети.',
    sent: 'Запрос отправлен. Результаты появятся на телевизоре.', invalid: 'Введите название до 200 символов.',
    badLink: 'Проверьте ссылку. Нужна magnet-ссылка с идентификатором BTIH или прямая ссылка на файл .torrent.',
    expired: 'Заново отсканируйте QR-код на телевизоре.',
    busy: 'Откройте «Поиск» на телевизоре и повторите попытку.', wait: 'Дождитесь обработки предыдущей ссылки или снова откройте «Поиск» на телевизоре.',
    offline: 'Проверьте Wi-Fi и откройте «Поиск» на телевизоре. Если адрес изменился, отсканируйте QR-код заново.',
    preparing: 'Телевизор получает список файлов…', accepted: 'Телевизор принял ссылку. Проверьте результат в разделе «Загрузки».',
    ADDED: 'Добавлено. Для просмотра откройте «Загрузки» на телевизоре.', EXISTS: 'Эта раздача уже есть в «Загрузках» на телевизоре.',
    BUFFER: 'Места мало. Плеер сохранит часть видео. Смотреть можно в «Загрузках» на телевизоре.',
    NO_METADATA: 'Не удалось получить список файлов. Проверьте ссылку и наличие раздающих.',
    NO_VIDEO: 'В раздаче нет подходящих видеофайлов.', BAD_FILE: 'Нужна прямая общедоступная ссылка на файл .torrent или magnet-ссылка.',
    SPACE: 'Не хватает места. Освободите память или смените хранилище в настройках плеера.',
    USB: 'Подключите USB-накопитель или смените хранилище в настройках плеера.', LARGE: 'Файл слишком велик для этого накопителя.',
    FAILED: 'Не удалось начать загрузку. Проверьте хранилище и подключение телевизора к сети.'
  },
  uk: {
    title: 'Пошук і завантаження', placeholder: 'Назва або посилання', submit: 'Знайти на телевізорі',
    hint: 'Введіть назву або продиктуйте її через мікрофон клавіатури. Для завантаження вставте magnet-посилання або пряме посилання на файл .torrent.',
    download: 'Додати до завантажень', linkHint: 'Плеєр завантажить усю роздачу. Для перегляду відкрийте «Завантаження» на телевізорі.',
    bookmark: 'Збережіть сторінку в закладках. Наступного разу відкрийте «Пошук» на телевізорі та підключіться до тієї ж домашньої мережі.',
    sent: 'Запит надіслано. Результати з’являться на телевізорі.', invalid: 'Введіть назву до 200 символів.',
    badLink: 'Перевірте посилання. Потрібне magnet-посилання з ідентифікатором BTIH або пряме посилання на файл .torrent.',
    expired: 'Знову відскануйте QR-код на телевізорі.',
    busy: 'Відкрийте «Пошук» на телевізорі та спробуйте ще раз.', wait: 'Зачекайте на обробку попереднього посилання або знову відкрийте «Пошук» на телевізорі.',
    offline: 'Перевірте Wi-Fi і відкрийте «Пошук» на телевізорі. Якщо адреса змінилася, відскануйте QR-код знову.',
    preparing: 'Телевізор отримує список файлів…', accepted: 'Телевізор отримав посилання. Перевірте результат у розділі «Завантаження».',
    ADDED: 'Додано. Для перегляду відкрийте «Завантаження» на телевізорі.', EXISTS: 'Ця роздача вже є в «Завантаженнях» на телевізорі.',
    BUFFER: 'Місця мало. Плеєр збереже частину відео. Дивіться в розділі «Завантаження» на телевізорі.',
    NO_METADATA: 'Не вдалося отримати список файлів. Перевірте посилання та наявність роздавачів.',
    NO_VIDEO: 'У роздачі немає сумісних відеофайлів.', BAD_FILE: 'Потрібне пряме загальнодоступне посилання на файл .torrent або magnet-посилання.',
    SPACE: 'Бракує місця. Звільніть пам’ять або змініть сховище в налаштуваннях плеєра.',
    USB: 'Підключіть USB-накопичувач або змініть сховище в налаштуваннях плеєра.', LARGE: 'Файл завеликий для цього накопичувача.',
    FAILED: 'Не вдалося почати завантаження. Перевірте сховище та підключення телевізора до мережі.'
  }
};
const lang = navigator.language.split('-')[0];
const t = messages[lang] || messages.en;
document.documentElement.lang = messages[lang] ? lang : 'en';
document.title = t.title + ' · TV Torrent Player';
const form = document.querySelector('form');
const field = document.querySelector('#query');
const button = document.querySelector('button');
const feedback = document.querySelector('#status');
document.querySelector('label').textContent = t.title;
field.placeholder = t.placeholder;
document.querySelector('footer').textContent = t.bookmark;
const validToken = () => /^#[\w-]{32}$/.test(location.hash);
const isLink = text => /^(magnet:|https?:\/\/)/i.test(text);
let sending = false;

function show(message, type = '') {
  feedback.className = type;
  feedback.textContent = message;
}
function torrentName(text) {
  try {
    const url = new URL(text);
    if (url.protocol === 'magnet:') return (url.searchParams.get('dn') || '').trim().slice(0, 200);
    const filename = url.pathname.split('/').pop();
    return /\.torrent$/i.test(filename) ? decodeURIComponent(filename.slice(0, -8)).slice(0, 200) : '';
  } catch { return ''; }
}
function update() {
  const text = field.value.trim();
  const link = isLink(text);
  form.classList.toggle('link', link);
  document.querySelector('#selection').textContent = link ? torrentName(text) : '';
  button.querySelector('span').textContent = link ? t.download : t.submit;
  document.querySelector('#hint').textContent = link ? t.linkHint : t.hint;
  field.setAttribute('enterkeyhint', link ? 'go' : 'search');
  button.disabled = sending || !validToken();
  if (!validToken()) show(t.expired, 'error');
}
update();
window.addEventListener('hashchange', () => { show(''); update(); });
field.oninput = () => { show(''); update(); };

async function post(path, body, token) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 6500);
  try {
    const response = await fetch(path, {
      method: 'POST', body, headers: {'X-TV-Search': token},
      signal: controller.signal, redirect: 'error', credentials: 'omit', cache: 'no-store'
    });
    return {status: response.status, text: await response.text()};
  } finally {
    clearTimeout(timeout);
  }
}

// Leaving Search closes the listener. The TV's transfer queue keeps the work.
async function progress(ticket, token) {
  const deadline = Date.now() + 60000;
  while (Date.now() < deadline && location.hash.slice(1) === token) {
    await new Promise(resolve => setTimeout(resolve, 1200));
    const reply = await post('/download/status', ticket, token);
    if (reply.status !== 200) break;
    if (reply.text !== 'PREPARING') return reply.text;
  }
  return null;
}

form.onsubmit = async event => {
  event.preventDefault();
  if (sending || !validToken()) return;
  const text = field.value.trim();
  const link = isLink(text);
  if (!link && (!text || text.length > 200)) return show(t.invalid, 'error');
  if (link && text.length > 16384) return show(t.badLink, 'error');
  const token = location.hash.slice(1);
  sending = true;
  field.readOnly = true;
  field.blur();
  update();
  show(link ? t.preparing : '', 'wait');
  let accepted = false;
  try {
    const reply = await post(link ? '/download' : '/search', text, token);
    if (reply.status !== 202) {
      const reason = {403:t.expired, 409:link ? t.wait : t.busy, 400:link ? t.badLink : t.invalid};
      return show(reason[reply.status] || t.offline, 'error');
    }
    if (!link) {
      field.value = '';
      return show(t.sent);
    }
    accepted = true;
    const result = await progress(reply.text, token);
    if (result && !['ADDED', 'EXISTS', 'BUFFER'].includes(result)) {
      return show(t[result] || t.FAILED, 'error');
    }
    field.value = '';
    show(result ? t[result] : t.accepted);
  } catch {
    show(accepted ? t.accepted : t.offline, accepted ? '' : 'error');
  } finally {
    sending = false;
    field.readOnly = false;
    update();
  }
};
