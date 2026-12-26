(() => {
  if (window !== window.top || !window.MiniNative || !navigator.mediaDevices) return;
  const native = window.MiniNative;
  let pending = null;
  let share = null;
  let inCall = false;

  navigator.mediaDevices.getDisplayMedia = () => new Promise((resolve, reject) => {
    pending?.reject(new DOMException('Cancelado', 'NotAllowedError'));
    pending = { resolve, reject };
    native.postMessage('share');
  });

  const finish = () => {
    if (!share) return;
    clearInterval(share.timer);
    share.audio?.close();
    share = null;
  };

  const start = (withAudio) => {
    finish();
    const canvas = document.createElement('canvas');
    canvas.width = 720;
    canvas.height = 1280;
    const paint = canvas.getContext('2d');
    paint.fillRect(0, 0, canvas.width, canvas.height);
    const stream = canvas.captureStream(0);
    const video = stream.getVideoTracks()[0];
    const current = share = { canvas, paint, video, audio: null, output: null, at: 0, image: null };
    const push = () => {
      if (current.image) paint.drawImage(current.image, 0, 0);
      else paint.fillRect(0, 0, canvas.width, canvas.height);
      video.requestFrame();
    };
    current.push = push;
    current.timer = setInterval(push, 500);
    if (withAudio) {
      current.audio = new AudioContext({ sampleRate: 48000 });
      current.output = current.audio.createMediaStreamDestination();
      current.audio.resume();
      stream.addTrack(current.output.stream.getAudioTracks()[0]);
    }
    stream.getTracks().forEach((track) => {
      const stop = track.stop.bind(track);
      track.stop = () => {
        stop();
        if (track === video && share === current) {
          finish();
          native.postMessage('stop');
        }
      };
    });
    push();
    return stream;
  };

  const picture = async (bytes) => {
    const current = share;
    try {
      const image = await createImageBitmap(new Blob([bytes], { type: 'image/jpeg' }));
      if (current !== share || !current) return;
      if (current.canvas.width !== image.width || current.canvas.height !== image.height) {
        current.canvas.width = image.width;
        current.canvas.height = image.height;
      }
      current.image?.close();
      current.image = image;
      current.push();
    } finally {
      native.postMessage('ack');
    }
  };

  const sound = (buffer) => {
    const context = share?.audio;
    if (!context) return;
    const data = new DataView(buffer, 1);
    const length = Math.floor(data.byteLength / 2);
    if (!length) return;
    const chunk = context.createBuffer(1, length, 48000);
    const samples = chunk.getChannelData(0);
    for (let i = 0; i < length; i += 1) samples[i] = data.getInt16(i * 2, true) / 32768;
    const source = context.createBufferSource();
    source.buffer = chunk;
    source.connect(share.output);
    if (share.at < context.currentTime || share.at > context.currentTime + 0.5) share.at = context.currentTime + 0.12;
    source.start(share.at);
    share.at += chunk.duration;
  };

  native.onmessage = ({ data }) => {
    if (typeof data !== 'string') {
      const type = new Uint8Array(data, 0, 1)[0];
      if (type === 0) picture(new Uint8Array(data, 1));
      else sound(data);
    } else if (data.startsWith('started')) {
      pending?.resolve(start(data === 'started-audio'));
      pending = null;
    } else if (data === 'denied') {
      pending?.reject(new DOMException('Negado', 'NotAllowedError'));
      pending = null;
    } else if (data === 'stopped' && share) {
      const video = share.video;
      finish();
      video.dispatchEvent(new Event('ended'));
    }
  };

  setInterval(() => {
    const now = Boolean(document.getElementById('leave-button')?.getClientRects().length);
    if (now === inCall) return;
    inCall = now;
    native.postMessage(now ? 'call-on' : 'call-off');
  }, 1500);

  // Ajustes da tela de chamada dentro do app: nada desliza e o botão Tela aparece.
  addEventListener('DOMContentLoaded', () => {
    const style = document.createElement('style');
    style.textContent = `
      html { overflow: hidden; overscroll-behavior: none; }
      body { overscroll-behavior: none; }
      .room-screen { position: fixed; inset: 0; min-height: 0; overflow: hidden; }
      #room-screen .control-dock .dock-button { flex: 0 1 62px; width: auto; min-width: 0; }
    `;
    document.head.append(style);
    document.getElementById('share-button')?.classList.remove('desktop-only');
  });

  native.postMessage('ready');
})();
