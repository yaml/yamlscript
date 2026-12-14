importScripts('./worker-support.js' + self.location.search);

self.onmessage = async ({data}) => {
  try {
    if (data.module) {
      const go = new Go();
      const instance = await WebAssembly.instantiate(data.module, go.importObject);
      go.run(instance).catch(error => self.postMessage({error: String(error)}));
      self.postMessage({ready: true});
      return;
    }
    const {input, format, width} = JSON.parse(data.request);
    const result = globalThis.gloat.exports['pane-output'](input, format, String(width ?? ''));
    self.postMessage(result.ok ? {text: result.value, error: ''} : {text: '', error: result.error});
  } catch (error) {
    self.postMessage({text: '', error: String(error)});
  }
};
