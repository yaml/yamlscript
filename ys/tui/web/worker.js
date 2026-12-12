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
    const args = JSON.parse(data.args);
    const exports = globalThis.gloat.exports;
    const result = args[0] === '--internal-tui-width'
      ? exports['pane-output'](data.input, args[2] === '-c' ? 'clojure' : args[3], args[1])
      : args[0] === '-c'
      ? exports['compile-source'](data.input)
      : exports['compiler-stage'](data.input, args[1]);
    self.postMessage(result.ok ? {text: result.value, error: ''} : {text: '', error: result.error});
  } catch (error) {
    self.postMessage({text: '', error: String(error)});
  }
};
