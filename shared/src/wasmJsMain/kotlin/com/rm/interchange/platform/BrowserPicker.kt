package com.rm.interchange.platform

import com.rm.interchange.sim.Packs

internal object BrowserPicker : Picker {
    override fun pickFile(onPicked: (ByteArray?) -> Unit) {
        choose(Packs.MAX_TOTAL) { bytes -> onPicked(bytes?.let(::kotlinBytes)) }
    }
}

private fun choose(max: Int, picked: (JsAny?) -> Unit): Unit = js("""{
    const input = document.createElement('input');
    input.type = 'file';
    input.style.display = 'none';
    document.body.appendChild(input);
    const finish = bytes => { input.remove(); picked(bytes); };
    input.addEventListener('cancel', () => finish(null), { once: true });
    input.addEventListener('change', () => {
        const file = input.files[0];
        if (!file || file.size > max) { finish(null); return; }
        file.arrayBuffer().then(bytes => finish(new Uint8Array(bytes)), () => finish(null));
    }, { once: true });
    input.click();
}""")
