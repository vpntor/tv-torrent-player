'use strict';
const messages = {
  en: {
    title: 'Search on TV', placeholder: 'Film or series title', submit: 'Search on TV',
    hint: 'Type a title or tap the microphone on your phone keyboard to dictate it.',
    bookmark: 'Save this page as a bookmark. Open Search on the TV before using it again on the same home network.',
    sent: 'Sent. Check the TV for results.', invalid: 'Enter a title of up to 200 characters.',
    expired: 'Scan the QR code on the TV again.',
    busy: 'Open the search field on the TV and try again.',
    offline: 'Check your Wi-Fi and open Search on the TV. If the address changed, scan the QR code again.'
  },
  ru: {
    title: 'Поиск на телевизоре', placeholder: 'Название фильма или сериала', submit: 'Найти на телевизоре',
    hint: 'Введите название или нажмите на микрофон на клавиатуре телефона и продиктуйте его.',
    bookmark: 'Сохраните страницу в закладках. В следующий раз откройте «Поиск» на телевизоре и подключитесь к той же домашней сети.',
    sent: 'Запрос отправлен. Результаты появятся на телевизоре.', invalid: 'Введите название до 200 символов.',
    expired: 'Заново отсканируйте QR-код на телевизоре.',
    busy: 'Откройте строку поиска на телевизоре и попробуйте снова.',
    offline: 'Проверьте Wi-Fi и откройте «Поиск» на телевизоре. Если адрес изменился, отсканируйте QR-код заново.'
  },
  uk: {
    title: 'Пошук на телевізорі', placeholder: 'Назва фільму або серіалу', submit: 'Знайти на телевізорі',
    hint: 'Введіть назву або натисніть на мікрофон на клавіатурі телефона й продиктуйте її.',
    bookmark: 'Збережіть сторінку в закладках. Наступного разу відкрийте «Пошук» на телевізорі та підключіться до тієї ж домашньої мережі.',
    sent: 'Запит надіслано. Результати з’являться на телевізорі.', invalid: 'Введіть назву до 200 символів.',
    expired: 'Знову відскануйте QR-код на телевізорі.',
    busy: 'Відкрийте рядок пошуку на телевізорі та спробуйте знову.',
    offline: 'Перевірте Wi-Fi та відкрийте «Пошук» на телевізорі. Якщо адреса змінилася, знову відскануйте QR-код.'
  }
};
const lang = navigator.language.split('-')[0];
const t = messages[lang] || messages.en;
document.documentElement.lang = messages[lang] ? lang : 'en';
document.title = t.title + ' · TV Torrent Player';
const form = document.querySelector('form');
const field = document.querySelector('input');
const button = document.querySelector('button');
const feedback = document.querySelector('#status');
document.querySelector('label').textContent = t.title;
field.placeholder = t.placeholder;
button.textContent = t.submit;
document.querySelector('#hint').textContent = t.hint;
document.querySelector('footer').textContent = t.bookmark;
function show(message) {
  feedback.classList.toggle('error', message !== t.sent);
  feedback.textContent = message;
}
function checkLink() {
  button.disabled = !/^#[\w-]{32}$/.test(location.hash);
  show(button.disabled ? t.expired : '');
}
checkLink();
window.addEventListener('hashchange', checkLink);
field.oninput = () => { if (!button.disabled) show(''); };
form.onsubmit = async event => {
  event.preventDefault();
  if (button.disabled) return;
  const query = field.value.trim();
  if (!query) return show(t.invalid);
  button.disabled = true;
  field.readOnly = true;
  field.blur();
  show('');
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 6500);
  try {
    const response = await fetch('/search', {
      method: 'POST', body: query, headers: {'X-TV-Search': location.hash.slice(1)},
      signal: controller.signal, redirect: 'error', credentials: 'omit'
    });
    if (response.status === 202) {
      field.value = '';
      show(t.sent);
    } else {
      show(({403:t.expired, 409:t.busy, 400:t.invalid})[response.status] || t.offline);
    }
  } catch {
    show(t.offline);
  } finally {
    clearTimeout(timeout);
    field.readOnly = false;
    button.disabled = false;
  }
};
