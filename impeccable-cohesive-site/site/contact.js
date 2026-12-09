const form = document.querySelector('#contact-form');
const result = document.querySelector('#result');
form.addEventListener('submit', event => {
  event.preventDefault();
  form.reset();
  result.textContent = 'Demo complete. No message was sent.';
});
form.addEventListener('input', () => { result.textContent = ''; });
form.querySelector('button').disabled = false;
