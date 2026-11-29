(async function () {
    const text = document.getElementById("loading-text");
    const bar = document.getElementById("loading-bar");
    const fill = document.getElementById("loading-fill");
    const amount = document.getElementById("loading-amount");

    // A Wasm module with one empty struct type.
    const wasmGcProbe = new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0, 1, 3, 1, 95, 0]);
    if (!window.WebAssembly?.validate(wasmGcProbe) ||
        !document.createElement("canvas").getContext("webgl2")) {
        text.textContent = "Interchange needs a browser with WebGL 2 and WebAssembly garbage collection.";
        return;
    }

    const fetchResource = window.fetch.bind(window);
    const sizes = await fetchResource("load-sizes.json")
        .then(response => response.ok ? response.json() : {})
        .catch(() => ({}));
    const total = Object.values(sizes).reduce((sum, size) => sum + size, 0);
    const loaded = new Map();
    function update(name, bytes) {
        if (!sizes[name]) return;
        loaded.set(name, bytes);
        const have = [...loaded.values()].reduce((sum, size) => sum + size, 0);
        bar.style.visibility = "visible";
        fill.style.width = `${Math.min(100, 100 * have / total)}%`;
        amount.textContent = `${(have / 1e6).toFixed(1)} of ${(total / 1e6).toFixed(1)} MB`;
        if (have >= total) text.textContent = "Starting Interchange…";
    }
    window.fetch = async function (input, options) {
        const response = await fetchResource(input, options);
        const name = new URL(response.url || ".", document.baseURI).pathname.split("/").pop();
        if (!sizes[name] || !response.ok || !response.body) return response;
        let bytes = 0;
        const stream = response.body.pipeThrough(new TransformStream({
            transform(chunk, controller) {
                bytes += chunk.byteLength;
                update(name, bytes);
                controller.enqueue(chunk);
            }
        }));
        return new Response(stream, {status: response.status, headers: response.headers});
    };

    const script = document.createElement("script");
    script.src = "interchange.js";
    script.onload = () => {
        update("interchange.js", sizes["interchange.js"]);
        if (!total) text.textContent = "Starting Interchange…";
    };
    script.onerror = () => { text.textContent = "Could not load Interchange. Reload to try again."; };
    document.head.appendChild(script);
})();
