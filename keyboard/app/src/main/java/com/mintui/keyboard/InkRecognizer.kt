package com.mintui.keyboard

import java.lang.reflect.Proxy

/**
 * Handwriting recognition using ML Kit Digital Ink, called through reflection so the app still compiles
 * whichever package layout the library version uses. If it is unavailable, state becomes FAILED with a message.
 */
class InkRecognizer private constructor(private val tag: String) {

    enum class State { IDLE, WORKING, READY, FAILED }

    var state = State.IDLE
        private set
    var message = ""
        private set
    private var recognizer: Any? = null
    private val waiters = ArrayList<(State, String) -> Unit>()

    companion object {
        private val cache = HashMap<String, InkRecognizer>()
        fun get(tag: String): InkRecognizer = cache.getOrPut(tag) { InkRecognizer(tag) }

        private val PKGS = listOf(
            "com.google.mlkit.vision.digitalink.recognition.",
            "com.google.mlkit.vision.digitalink."
        )

        private fun cls(n: String): Class<*> {
            for (p in PKGS) {
                try { return Class.forName(p + n) } catch (_: ClassNotFoundException) { }
            }
            throw ClassNotFoundException(n)
        }

        private fun common(n: String): Class<*> = Class.forName("com.google.mlkit.common.model." + n)
        private fun inner(outer: Class<*>, n: String): Class<*> = Class.forName(outer.name + "$" + n)

        private fun onTask(task: Any, ok: (Any?) -> Unit, fail: (Throwable) -> Unit) {
            val taskCls = Class.forName("com.google.android.gms.tasks.Task")
            val sCls = Class.forName("com.google.android.gms.tasks.OnSuccessListener")
            val fCls = Class.forName("com.google.android.gms.tasks.OnFailureListener")
            val sl = Proxy.newProxyInstance(sCls.classLoader, arrayOf(sCls)) { _, m, a ->
                when (m.name) {
                    "onSuccess" -> { ok(a?.getOrNull(0)); null }
                    "hashCode" -> 0
                    "equals" -> false
                    else -> null
                }
            }
            val fl = Proxy.newProxyInstance(fCls.classLoader, arrayOf(fCls)) { _, m, a ->
                when (m.name) {
                    "onFailure" -> { fail((a?.getOrNull(0) as? Throwable) ?: RuntimeException("failed")); null }
                    "hashCode" -> 0
                    "equals" -> false
                    else -> null
                }
            }
            taskCls.getMethod("addOnSuccessListener", sCls).invoke(task, sl)
            taskCls.getMethod("addOnFailureListener", fCls).invoke(task, fl)
        }
    }

    private fun set(s: State, m: String) {
        state = s; message = m
        val snapshot = ArrayList(waiters)
        if (s == State.READY || s == State.FAILED) waiters.clear()
        snapshot.forEach { it(s, m) }
    }

    /** Downloads the language model if needed. [cb] gets progress messages and the final READY/FAILED. */
    fun prepare(cb: ((State, String) -> Unit)? = null) {
        when (state) {
            State.READY -> { cb?.invoke(state, message); return }
            State.WORKING -> { if (cb != null) waiters.add(cb); return }
            else -> { if (cb != null) waiters.add(cb); begin() }
        }
    }

    private fun begin() {
        set(State.WORKING, "Preparing handwriting…")
        try {
            val idCls = cls("DigitalInkRecognitionModelIdentifier")
            val id = idCls.getMethod("fromLanguageTag", String::class.java).invoke(null, tag)
            if (id == null) { set(State.FAILED, "Handwriting language $tag is not supported"); return }
            val modelCls = cls("DigitalInkRecognitionModel")
            val mb = modelCls.getMethod("builder", idCls).invoke(null, id)
            val model = inner(modelCls, "Builder").getMethod("build").invoke(mb)!!
            val remote = common("RemoteModel")
            val mgrCls = Class.forName("com.google.mlkit.common.model.RemoteModelManager")
            val mgr = mgrCls.getMethod("getInstance").invoke(null)!!
            val has = mgrCls.getMethod("isModelDownloaded", remote).invoke(mgr, model)!!
            onTask(has, { yes ->
                if (yes == true) finish(model) else download(model, mgr, mgrCls, remote)
            }, { set(State.FAILED, "Handwriting unavailable on this device") })
        } catch (t: Throwable) {
            set(State.FAILED, "Handwriting unavailable on this device")
        }
    }

    private fun download(model: Any, mgr: Any, mgrCls: Class<*>, remote: Class<*>) {
        try {
            set(State.WORKING, "Downloading handwriting model ($tag)…")
            val dcCls = common("DownloadConditions")
            val dcB = inner(dcCls, "Builder").getDeclaredConstructor().newInstance()
            val dc = dcB.javaClass.getMethod("build").invoke(dcB)
            val task = mgrCls.getMethod("download", remote, dcCls).invoke(mgr, model, dc)!!
            onTask(task, { finish(model) }, { set(State.FAILED, "Model download failed. Check your connection.") })
        } catch (t: Throwable) {
            set(State.FAILED, "Model download failed")
        }
    }

    private fun finish(model: Any) {
        try {
            val optCls = cls("DigitalInkRecognizerOptions")
            val ob = optCls.getMethod("builder", cls("DigitalInkRecognitionModel")).invoke(null, model)
            val opts = inner(optCls, "Builder").getMethod("build").invoke(ob)
            recognizer = cls("DigitalInkRecognition").getMethod("getClient", optCls).invoke(null, opts)
            set(State.READY, "Ready")
        } catch (t: Throwable) {
            set(State.FAILED, "Handwriting unavailable on this device")
        }
    }

    fun recognize(strokes: List<List<InkPadView.Pt>>, cb: (String?) -> Unit) {
        val r = recognizer
        if (r == null) { cb(null); return }
        try {
            val inkCls = cls("Ink")
            val ibCls = inner(inkCls, "Builder")
            val strokeCls = inner(inkCls, "Stroke")
            val sbCls = inner(strokeCls, "Builder")
            val ptCls = inner(inkCls, "Point")
            val create = ptCls.getMethod("create",
                Float::class.javaPrimitiveType, Float::class.javaPrimitiveType, Long::class.javaPrimitiveType)
            val addPoint = sbCls.getMethod("addPoint", ptCls)
            val buildStroke = sbCls.getMethod("build")
            val newStroke = strokeCls.getMethod("builder")
            val addStroke = ibCls.getMethod("addStroke", strokeCls)

            val ib = inkCls.getMethod("builder").invoke(null)
            for (s in strokes) {
                val sb = newStroke.invoke(null)
                for (p in s) addPoint.invoke(sb, create.invoke(null, p.x, p.y, p.t))
                addStroke.invoke(ib, buildStroke.invoke(sb))
            }
            val ink = ibCls.getMethod("build").invoke(ib)
            val task = cls("DigitalInkRecognizer").getMethod("recognize", inkCls).invoke(r, ink)!!
            onTask(task, { res -> cb(extract(res)) }, { cb(null) })
        } catch (t: Throwable) {
            cb(null)
        }
    }

    private fun extract(res: Any?): String? {
        return try {
            val list = cls("RecognitionResult").getMethod("getCandidates").invoke(res) as List<*>
            val first = list.firstOrNull() ?: return null
            cls("RecognitionCandidate").getMethod("getText").invoke(first) as? String
        } catch (t: Throwable) { null }
    }
}
