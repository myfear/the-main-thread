'use strict';
const byId = id => document.getElementById(id);
const canvas = document.querySelector('canvas');
const ctx = canvas.getContext('2d');
const width = canvas.width, height = canvas.height;
const pixels = new Uint32Array(width * height);
const follow = byId('follow');
const cursor = byId('cursor');
let selected = -1, last = -1, sequence = null;
const hex = (n, digits) => n.toString(16).padStart(digits, '0');

function inspect(index) {
    selected = index;
    cursor.hidden = index < 0;
    const x = index % width, y = Math.floor(index / width);
    const argb = pixels[index];
    cursor.style.left = (x + .5) * 100 / width + '%';
    cursor.style.top = (y + .5) * 100 / height + '%';
    byId('position').textContent = index < 0 ? 'No selection' : 'X ' + x + '   Y ' + y;
    const color = '#' + hex(argb & 0xffffff, 6);
    byId('swatch').style.background = argb ? color : 'transparent';
    byId('color').textContent = argb ? color + ' · ARGB ' + hex(argb, 8) : 'Unpainted';
    const address = byId('address');
    if (argb) {
        const lower = [x, y, argb >>> 16, argb & 65535].map(n => hex(n, 4)).join(':');
        address.replaceChildren('fd42:7069:7865:0001:', document.createElement('wbr'), lower);
    } else {
        address.textContent = index < 0 ? 'Waiting for the first pixel.' : 'No ping for this pixel.';
    }
}

canvas.onclick = event => {
    const rect = canvas.getBoundingClientRect();
    const x = Math.min(width - 1, Math.floor((event.clientX - rect.left) * width / rect.width));
    const y = Math.min(height - 1, Math.floor((event.clientY - rect.top) * height / rect.height));
    follow.checked = false;
    inspect(y * width + x);
};
canvas.onkeydown = event => {
    if (!['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(event.key)) return;
    event.preventDefault();
    follow.checked = false;
    const start = Math.max(0, selected);
    let x = start % width, y = Math.floor(start / width);
    if (event.key === 'ArrowLeft') x = Math.max(0, x - 1);
    if (event.key === 'ArrowRight') x = Math.min(width - 1, x + 1);
    if (event.key === 'ArrowUp') y = Math.max(0, y - 1);
    if (event.key === 'ArrowDown') y = Math.min(height - 1, y + 1);
    inspect(y * width + x);
};
follow.onchange = () => { if (follow.checked) inspect(last); };

function render(data) {
    const frame = new DataView(data);
    const kind = frame.getUint8(0), next = frame.getBigUint64(1), newest = frame.getInt32(9);
    const size = frame.byteLength - 13;
    if (newest < -1 || newest >= pixels.length) throw Error('Bad position');
    if (kind === 0 && size === pixels.length * 4) {
        ctx.clearRect(0, 0, width, height);
    } else if (kind !== 1 || sequence === null || next !== sequence + 1n || !size || size % 8) {
        throw Error('Need snapshot');
    }
    for (let offset = 13, i = 0; offset < frame.byteLength; i++) {
        const index = kind === 0 ? i : frame.getUint32(offset);
        if (kind === 1) offset += 4;
        if (index >= pixels.length) throw Error('Bad index');
        const argb = frame.getUint32(offset);
        offset += 4;
        pixels[index] = argb;
        if (argb) {
            ctx.fillStyle = '#' + hex(argb & 0xffffff, 6);
            ctx.fillRect(index % width, Math.floor(index / width), 1, 1);
        }
    }
    sequence = next;
    last = newest;
    byId('sequence').textContent = String(next);
    inspect(follow.checked ? last : selected);
}

function connect() {
    sequence = null;
    const socket = new WebSocket('ws://' + location.host + '/canvas');
    socket.binaryType = 'arraybuffer';
    socket.onmessage = event => {
        try {
            render(event.data);
            socket.send(String(sequence));
            byId('connection').textContent = 'Connected';
            byId('connection').className = '';
        } catch {
            socket.close(4000, 'Need snapshot');
        }
    };
    socket.onclose = () => {
        byId('connection').textContent = 'Disconnected · retrying';
        byId('connection').className = 'error';
        setTimeout(connect, 1500);
    };
}
async function stats() {
    const output = byId('capture');
    try {
        const response = await fetch('/stats', {cache: 'no-store', signal: AbortSignal.timeout(2500)});
        if (!response.ok) throw Error();
        const fields = Object.fromEntries((await response.text()).trim().split('\n').map(s => s.split('=')));
        document.querySelectorAll('dd').forEach(el => el.textContent = fields[el.id]);
        output.className = ['pipe', 'direct', 'off'].includes(fields.capture) ? '' : 'error';
        output.textContent = ({
            off: 'Capture is off. Start ./macos-lab run in Terminal to receive pings.',
            pipe: 'lo0 · Capture pipe. Run ./macos-lab pink or ./macos-lab cyan in another terminal.',
            direct: 'lo0 · Direct capture. Only locally routed lab addresses are safe to ping.',
            ended: 'Capture ended. Stop the app and restart ./macos-lab run.',
            failed: 'Capture failed. Check Terminal and restart with ./macos-lab run.'
        })[fields.capture] || 'Unknown capture mode.';
    } catch {
        output.className = 'error';
        output.textContent = 'Cannot reach the lab. Showing the last known state.';
    }
    setTimeout(stats, 1000);
}
connect();
stats();
