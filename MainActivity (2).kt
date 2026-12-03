package com.shortsaver.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

private val GREEN = Color.rgb(46, 158, 79)
private val GRAY = Color.rgb(85, 85, 95)
private val BLUE = Color.rgb(70, 70, 120)

private const val DESC = "Dota 2 — многопользовательская командная компьютерная игра в жанре MOBA, разработанная и изданная корпорацией Valve. Игра является идейным продолжением DotA — пользовательской карты-модификации для игры Warcraft III: Reign of Chaos и дополнения к ней Warcraft III: The Frozen Throne. Игра изображает сражение на карте с симметричной структурой, в противоположных углах которой расположены базы двух команд; в командах по пять игроков, управляющих разными «героями» — персонажами с различными наборами способностей и характеристиками. Для победы в матче команда должна уничтожить «крепость» на базе вражеской стороны и защитить от уничтожения собственную «крепость». Dota 2 работает по модели free-to-play с элементами микроплатежей."
private const val TAGS1 = "#старыйбог #zxcursed #lizok #twitch #дота2"
private const val TAGS2 = "#головач #витчблейд #дахак #twitch #дота2"

private const val REQ_CLIP = 11
private const val REQ_BANNER = 12

data class Info(val dur: Double, val w: Int, val h: Int, val hasAudio: Boolean, val desc: String)
data class Graph(val graph: String, val pts: List<Double>, val total: Double)

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences

    private lateinit var url: EditText
    private lateinit var format: Spinner
    private lateinit var quality: Spinner
    private lateinit var playlist: CheckBox
    private lateinit var swAuto: Switch
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var download: Button

    private lateinit var clipLabel: TextView
    private lateinit var bannerLabel: TextView
    private lateinit var wordInput: EditText
    private lateinit var swWord: Switch
    private lateinit var swBlur: Switch
    private lateinit var swTags: Switch
    private lateinit var tagSpinner: Spinner
    private lateinit var montageBtn: Button
    private lateinit var mprogress: ProgressBar
    private lateinit var mstatus: TextView
    private lateinit var copyBtn: Button
    private lateinit var logView: TextView

    @Volatile private var ready = false
    @Volatile private var downloading = false
    @Volatile private var montageBusy = false
    private var clipFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("shortsaver", Context.MODE_PRIVATE)
        buildUi()
        val shared = if (intent?.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        if (!shared.isNullOrBlank()) url.setText(shared)
        refreshDownloadButton()
        refreshMontageButton()
        refreshBannerLabel()
        status.text = "Запуск движка…"
        executor.execute {
            try {
                val bf = File(filesDir, "banner.mp4")
                if (!bf.exists()) assets.open("banner.mp4").use { input -> bf.outputStream().use { input.copyTo(it) } }
            } catch (e: Exception) { }
            main.post { refreshBannerLabel() }
            try {
                val old = File(getExternalFilesDir(null), "ShortSaver").listFiles()
                old?.forEach { if (System.currentTimeMillis() - it.lastModified() > 86400000L) it.delete() }
            } catch (e: Exception) { }
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                ready = true
                main.post { status.text = "Обновляю движок yt-dlp…" }
                try { YoutubeDL.getInstance().updateYoutubeDL(application) } catch (e: Exception) { }
                main.post { status.text = "Готово к загрузке" }
            } catch (e: Exception) {
                main.post { status.text = "Ошибка запуска движка: ${e.message}" }
            }
        }
    }

    // ---------------- UI ----------------

    private fun label(text: String, size: Float = 16f) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(Color.WHITE); setPadding(0, 12, 0, 8)
    }

    private fun makeButton(text: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        this.text = text; setTextColor(Color.WHITE); setBackgroundColor(color); setAllCaps(false)
        setOnClickListener { onClick() }
    }

    private fun makeSwitch(text: String, key: String, def: Boolean): Switch = Switch(this).apply {
        this.text = text; setTextColor(Color.WHITE); textSize = 16f
        isChecked = prefs.getBoolean(key, def)
        setPadding(0, 10, 0, 10)
        setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply() }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 30, 24, 40); setBackgroundColor(Color.rgb(18, 18, 24)) }

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logo = ImageView(this).apply { setImageResource(R.drawable.ic_launcher) }
        head.addView(logo, LinearLayout.LayoutParams(160, 160))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 0, 0, 0) }
        titles.addView(label("ShortSaver", 28f))
        titles.addView(label("Скачать • Смонтировать • Готово", 14f))
        head.addView(titles)
        root.addView(head)

        // ----- загрузка -----
        root.addView(label("1. Загрузка", 20f))
        url = EditText(this).apply {
            hint = "Вставь ссылку YouTube или Shorts"; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
            inputType = InputType.TYPE_TEXT_VARIATION_URI; setPadding(14, 12, 14, 12); setBackgroundColor(Color.rgb(40, 40, 50))
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { refreshDownloadButton() }
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            })
        }
        root.addView(url, LinearLayout.LayoutParams(-1, 150))
        root.addView(label("Формат"))
        format = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("MP4 — видео", "MP3 — аудио")) }
        root.addView(format)
        root.addView(label("Качество видео"))
        quality = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Максимальное", "1080p", "720p", "480p", "360p")) }
        root.addView(quality)
        playlist = CheckBox(this).apply { text = "Скачать весь плейлист"; setTextColor(Color.WHITE) }
        root.addView(playlist)
        swAuto = makeSwitch("Монтировать сразу после загрузки", "auto", false)
        root.addView(swAuto)
        download = makeButton("Скачать", GRAY) { startDownload() }
        root.addView(download, LinearLayout.LayoutParams(-1, 160))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        root.addView(progress, LinearLayout.LayoutParams(-1, 30))
        status = label("")
        root.addView(status)

        // ----- монтаж -----
        root.addView(label("2. Автомонтаж", 20f))
        clipLabel = label("Ролик: не выбран", 14f)
        root.addView(clipLabel)
        root.addView(makeButton("Выбрать ролик из галереи", BLUE) { pick(REQ_CLIP) }, LinearLayout.LayoutParams(-1, 140))
        bannerLabel = label("", 14f)
        root.addView(bannerLabel)
        root.addView(makeButton("Выбрать / заменить баннер RubUP", BLUE) { pick(REQ_BANNER) }, LinearLayout.LayoutParams(-1, 140))

        wordInput = EditText(this).apply {
            hint = "Слово на ролике"; setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
            inputType = InputType.TYPE_CLASS_TEXT; setPadding(14, 12, 14, 12); setBackgroundColor(Color.rgb(40, 40, 50))
        }
        root.addView(wordInput, LinearLayout.LayoutParams(-1, 150))
        swWord = makeSwitch("Слово на ролике (затуманивание)", "word", true)
        root.addView(swWord)
        swBlur = makeSwitch("Блюр по бокам (горизонтальное видео)", "blur", true)
        root.addView(swBlur)
        swTags = makeSwitch("Хэштеги (кнопка копирования)", "tags", true)
        root.addView(swTags)
        tagSpinner = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("1 — old_cursed_lizok", "2 — lena_witch_others")) }
        root.addView(tagSpinner)
        tagSpinner.visibility = if (swTags.isChecked) View.VISIBLE else View.GONE
        swTags.setOnCheckedChangeListener { _, v ->
            prefs.edit().putBoolean("tags", v).apply()
            tagSpinner.visibility = if (v) View.VISIBLE else View.GONE
            if (!v) copyBtn.visibility = View.GONE
        }

        montageBtn = makeButton("Смонтировать", GRAY) { startMontage() }
        root.addView(montageBtn, LinearLayout.LayoutParams(-1, 160))
        mprogress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        root.addView(mprogress, LinearLayout.LayoutParams(-1, 30))
        mstatus = label("")
        root.addView(mstatus)
        logView = TextView(this).apply { textSize = 11f; setTextColor(Color.LTGRAY); setTextIsSelectable(true); setPadding(0, 8, 0, 8) }
        root.addView(logView)
        copyBtn = makeButton("Скопировать описание и хэштеги", GREEN) { copyTags() }
        copyBtn.visibility = View.GONE
        root.addView(copyBtn, LinearLayout.LayoutParams(-1, 150))

        root.addView(label("Скачивай и монтируй только материалы, на которые у тебя есть права.", 12f))
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun validUrl(raw: String) =
        raw.matches(Regex("(?i)^https?://(www\\.)?(youtube\\.com|youtu\\.be|m\\.youtube\\.com|music\\.youtube\\.com)/.*"))

    private fun refreshDownloadButton() {
        val ok = validUrl(url.text.toString().trim()) && !downloading
        download.setBackgroundColor(if (ok) GREEN else GRAY)
    }

    private fun refreshMontageButton() {
        val ok = clipFile != null && !montageBusy
        montageBtn.setBackgroundColor(if (ok) GREEN else GRAY)
    }

    private fun refreshBannerLabel() {
        val has = File(filesDir, "banner.mp4").exists()
        bannerLabel.text = if (has) "Баннер RubUP: загружен ✓" else "Баннер RubUP: не выбран (монтаж без баннера)"
    }

    private fun copyTags() {
        val tags = if (tagSpinner.selectedItemPosition == 0) TAGS1 else TAGS2
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("tags", "$DESC $tags"))
        Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show()
    }

    // ---------------- выбор файлов ----------------

    private fun pick(req: Int) {
        val i = Intent(Intent.ACTION_GET_CONTENT)
        i.type = "video/*"
        i.addCategory(Intent.CATEGORY_OPENABLE)
        startActivityForResult(i, req)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        if (requestCode == REQ_CLIP) {
            clipLabel.text = "Ролик: копирую…"
            executor.execute {
                try {
                    val f = File(cacheDir, "clip_in.mp4")
                    contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                    clipFile = f
                    main.post { clipLabel.text = "Ролик: выбран из галереи"; refreshMontageButton() }
                } catch (e: Exception) {
                    main.post { clipLabel.text = "Не удалось открыть ролик: ${e.message}" }
                }
            }
        } else if (requestCode == REQ_BANNER) {
            executor.execute {
                try {
                    val f = File(filesDir, "banner.mp4")
                    contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                    main.post { refreshBannerLabel() }
                } catch (e: Exception) {
                    main.post { bannerLabel.text = "Не удалось открыть баннер: ${e.message}" }
                }
            }
        }
    }

    // ---------------- экспорт ----------------

    private fun exportToDownloads(file: File, name: String): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val mime = if (file.extension.equals("mp3", true)) "audio/mpeg" else "video/mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/ShortSaver")
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
        return true
    }

    // ---------------- загрузка ----------------

    private fun normalizeUrl(raw: String): String {
        val m = Regex("(?i)youtube\\.com/shorts/([A-Za-z0-9_-]{6,})").find(raw)
        return if (m != null) "https://www.youtube.com/watch?v=${m.groupValues[1]}" else raw
    }

    private fun startDownload() {
        val raw = url.text.toString().trim()
        if (!validUrl(raw)) { status.text = "Вставь корректную ссылку YouTube или Shorts"; return }
        if (!ready) { status.text = "Движок ещё запускается, подожди"; return }
        if (downloading) return
        val link = normalizeUrl(raw)
        downloading = true
        refreshDownloadButton()
        progress.progress = 0
        status.text = "Подготовка загрузки…"
        executor.execute {
            try {
                val dir = File(getExternalFilesDir(null), "ShortSaver").apply { mkdirs() }
                val before = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
                val request = YoutubeDLRequest(link)
                request.addOption("--no-warnings")
                request.addOption("--no-mtime")
                request.addOption("--newline")
                if (playlist.isChecked) request.addOption("--yes-playlist") else request.addOption("--no-playlist")
                request.addOption("-o", File(dir, "%(title).150B [%(id)s].%(ext)s").absolutePath)
                if (format.selectedItemPosition == 1) {
                    request.addOption("-x")
                    request.addOption("--audio-format", "mp3")
                    request.addOption("--audio-quality", "0")
                } else {
                    val h = when (quality.selectedItemPosition) { 1 -> 1080; 2 -> 720; 3 -> 480; 4 -> 360; else -> 0 }
                    val selector = if (h == 0) "bv*+ba/b" else "bv*[height<=$h]+ba/b[height<=$h]"
                    request.addOption("-f", selector)
                    request.addOption("-S", "res,ext:mp4:m4a")
                    request.addOption("--merge-output-format", "mp4")
                }
                YoutubeDL.getInstance().execute(request) { p, eta, line ->
                    main.post {
                        progress.progress = p.toInt().coerceIn(0, 100)
                        status.text = if (eta > 0) "Загрузка: ${p.toInt()}% • осталось ~${eta} сек." else line.take(150)
                    }
                }
                val newFiles = dir.listFiles()?.filter {
                    it.name !in before && it.extension.lowercase() in listOf("mp4", "mp3", "mkv", "webm", "m4a")
                } ?: emptyList()
                var exported = 0
                for (f in newFiles) { try { if (exportToDownloads(f, f.name)) exported++ } catch (e: Exception) { } }
                val where = if (exported > 0) "Загрузки/ShortSaver" else dir.absolutePath
                val vid = newFiles.firstOrNull { it.extension.lowercase() in listOf("mp4", "mkv", "webm") }
                main.post {
                    status.text = "Готово! Файлов: ${newFiles.size}. Папка: $where"
                    progress.progress = 100
                    downloading = false
                    refreshDownloadButton()
                    if (vid != null) {
                        clipFile = vid
                        clipLabel.text = "Ролик: ${vid.name}"
                        refreshMontageButton()
                        if (swAuto.isChecked && newFiles.size == 1) startMontage()
                    }
                }
            } catch (e: Exception) {
                main.post {
                    status.text = "Ошибка: ${e.message ?: e.javaClass.simpleName}"
                    downloading = false
                    refreshDownloadButton()
                }
            }
        }
    }

    // ---------------- ffmpeg ----------------

    private fun ffmpegBin(): File {
        val dir = File(applicationInfo.nativeLibraryDir)
        val files = dir.listFiles() ?: emptyArray<File>()
        val bin = files.firstOrNull { it.name == "libffmpeg.so" }
            ?: files.firstOrNull { it.name.contains("ffmpeg") && !it.name.contains("zip") }
        if (bin == null) throw Exception("ffmpeg не найден. Файлы: " + files.joinToString { it.name })
        return bin
    }

    private fun libPath(): String {
        val dirs = linkedSetOf<String>()
        dirs.add(applicationInfo.nativeLibraryDir)
        try {
            noBackupFilesDir.walkTopDown().forEach { f ->
                if (f.isFile && f.name.endsWith(".so")) f.parentFile?.let { dirs.add(it.absolutePath) }
            }
        } catch (e: Exception) { }
        return dirs.joinToString(":")
    }

    private fun startProc(args: List<String>): Process {
        val pb = ProcessBuilder(args)
        pb.redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = libPath()
        return pb.start()
    }

    private fun runCapture(args: List<String>): String {
        val p = startProc(args)
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out
    }

    private fun probe(bin: File, f: File): Info {
        val out = runCapture(listOf(bin.absolutePath, "-hide_banner", "-i", f.absolutePath))
        val dm = Regex("Duration: (\\d+):(\\d+):(\\d+\\.?\\d*)").find(out)
            ?: throw Exception("Не удалось прочитать видео. " + out.takeLast(200))
        val dur = dm.groupValues[1].toDouble() * 3600 + dm.groupValues[2].toDouble() * 60 + dm.groupValues[3].toDouble()
        val vm = Regex("Video:.*?, (\\d{2,5})x(\\d{2,5})").find(out)
        var w = vm?.groupValues?.get(1)?.toInt() ?: 1080
        var h = vm?.groupValues?.get(2)?.toInt() ?: 1920
        if (Regex("rotation of -?(90|270)").containsMatchIn(out)) { val t = w; w = h; h = t }
        val desc = out.lines().firstOrNull { it.contains("Video:") }?.trim() ?: ""
        return Info(dur, w, h, out.contains("Audio:"), desc)
    }

    private fun videoCodecArgs(bin: File): List<String> {
        val enc = runCapture(listOf(bin.absolutePath, "-hide_banner", "-encoders"))
        return if (enc.contains("libx264"))
            listOf("-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p")
        else
            listOf("-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p")
    }

    private fun runFfmpeg(bin: File, args: List<String>, total: Double): List<String> {
        val cmd = ArrayList<String>()
        cmd.add(bin.absolutePath)
        cmd.addAll(args)
        val p = startProc(cmd)
        val tail = ArrayList<String>()
        val rx = Regex("time=(\\d+):(\\d+):(\\d+\\.?\\d*)")
        p.inputStream.bufferedReader().forEachLine { line ->
            val m = rx.find(line)
            if (m != null) {
                val sec = m.groupValues[1].toDouble() * 3600 + m.groupValues[2].toDouble() * 60 + m.groupValues[3].toDouble()
                val pct = ((sec / total) * 100).toInt().coerceIn(0, 99)
                main.post { mprogress.progress = pct; mstatus.text = "Монтаж: $pct%" }
            } else {
                tail.add(line)
                if (tail.size > 12) tail.removeAt(0)
            }
        }
        val code = p.waitFor()
        if (code != 0) throw Exception("ffmpeg код $code: " + tail.joinToString(" | "))
        return tail
    }

    private fun prepareBanner(bin: File): File {
        val raw = File(filesDir, "banner.mp4")
        val norm = File(filesDir, "banner_norm.mp4")
        val stamp = File(filesDir, "banner_norm.stamp")
        val key = "${raw.length()}_${raw.lastModified()}"
        if (norm.exists() && stamp.exists() && stamp.readText() == key) return norm
        norm.delete()
        stamp.delete()
        val args = ArrayList<String>()
        args.addAll(listOf("-v", "warning", "-stats", "-nostdin", "-y", "-i", raw.absolutePath))
        args.addAll(listOf("-vf", "scale=1080:-2,fps=30,format=yuv420p,setsar=1"))
        args.addAll(listOf("-af", "aresample=48000,aformat=sample_fmts=fltp:channel_layouts=stereo"))
        args.addAll(videoCodecArgs(bin))
        args.addAll(listOf("-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", norm.absolutePath))
        main.post { mstatus.text = "Готовлю баннер…" }
        runFfmpeg(bin, args, probe(bin, raw).dur)
        stamp.writeText(key)
        return norm
    }

    private fun bannerLooksStatic(bin: File, f: File, dur: Double): Boolean {
        val a = File(cacheDir, "bchk_a.png")
        val b = File(cacheDir, "bchk_b.png")
        a.delete()
        b.delete()
        runCapture(listOf(bin.absolutePath, "-v", "error", "-y", "-ss", "0.1", "-i", f.absolutePath, "-frames:v", "1", a.absolutePath))
        runCapture(listOf(bin.absolutePath, "-v", "error", "-y", "-ss", String.format(Locale.US, "%.2f", dur * 0.6), "-i", f.absolutePath, "-frames:v", "1", b.absolutePath))
        return a.exists() && b.exists() && a.readBytes().contentEquals(b.readBytes())
    }

    // ---------------- правила баннера ----------------

    private fun positions(d: Double): List<Double> {
        if (d <= 70) return listOf(d / 2)
        val pos = ArrayList<Double>()
        val full = (d / 60).toInt()
        for (m in 0 until full) pos.add(60.0 * m + 30)
        val rem = d - 60 * full
        if (rem > 10) pos.add(60.0 * full + rem / 2)
        return pos
    }

    private fun plan(d: Double, bd: Double): Pair<Double, List<Double>> {
        for (n in 1 until 60) {
            val f = d + n * bd
            val ps = positions(f)
            if (ps.size == n) return Pair(f, ps)
        }
        val f = d + bd
        return Pair(f, positions(f))
    }

    private fun f3(x: Double) = String.format(Locale.US, "%.3f", x)

    private fun buildGraph(sw: Int, sh: Int, blur: Boolean, word: Boolean, wy: Int, d: Double, bd: Double, hasBanner: Boolean): Graph {
        val g = ArrayList<String>()
        if (blur && sw > sh) {
            g.add("[0:v]split[a][b];[a]scale=270:480:force_original_aspect_ratio=increase,crop=270:480,boxblur=10:3,scale=1080:1920,eq=brightness=-0.08[bg];[b]scale=1080:-2[fg];[bg][fg]overlay=(W-w)/2:(H-h)/2,fps=30,format=yuv420p,setsar=1[v0]")
        } else {
            g.add("[0:v]scale=1080:1920:force_original_aspect_ratio=decrease,pad=1080:1920:(ow-iw)/2:(oh-ih)/2:black,fps=30,format=yuv420p,setsar=1[v0]")
        }
        if (word) {
            g.add("[1:v]format=rgba,setpts=PTS+0/TB[w];[v0][w]overlay=0:$wy:eof_action=pass:format=auto,format=yuv420p[base]")
        } else {
            g.add("[v0]null[base]")
        }
        val normA = "aresample=48000,aformat=sample_fmts=fltp:channel_layouts=stereo"
        if (!hasBanner) {
            g.add("[base]null[vo]")
            g.add("[0:a]$normA[ao]")
            return Graph(g.joinToString(";"), emptyList(), d)
        }
        val pl = plan(d, bd)
        val total = pl.first
        val fp = pl.second
        val pts = ArrayList<Double>()
        for (i in fp.indices) pts.add(minOf(maxOf(fp[i] - i * bd, 0.0), d))
        val n = pts.size
        val nm = n + 1
        val bounds = ArrayList<Double>()
        bounds.add(0.0); bounds.addAll(pts); bounds.add(d)
        val first = if (word) 2 else 1
        val sb1 = StringBuilder("[base]split=${nm + n}")
        for (i in 0 until nm + n) sb1.append("[mv$i]")
        g.add(sb1.toString())
        val sb2 = StringBuilder("[0:a]$normA,asplit=$nm")
        for (i in 0 until nm) sb2.append("[ma$i]")
        g.add(sb2.toString())
        val labels = StringBuilder()
        var k = 0
        for (i in 0 until nm) {
            val s = bounds[i]
            val e = bounds[i + 1]
            g.add("[mv$i]trim=${f3(s)}:${f3(e)},setpts=PTS-STARTPTS[v$k]")
            g.add("[ma$i]atrim=${f3(s)}:${f3(e)},asetpts=PTS-STARTPTS[a$k]")
            labels.append("[v$k][a$k]")
            k++
            if (i < n) {
                val t = pts[i]
                val fi = nm + i
                val bi = first + i
                g.add("[mv$fi]trim=start=${f3(t)}:end=${f3(t + 0.2)},setpts=PTS-STARTPTS,trim=end_frame=1,tpad=stop_mode=clone:stop_duration=${f3(bd)}[fr$i]")
                g.add("[$bi:v]fps=30,format=yuv420p,setsar=1,scale=1080:-2,setpts=PTS-STARTPTS[bn$i]")
                g.add("[fr$i][bn$i]overlay=0:(H-h)/2:shortest=1[v$k]")
                g.add("[$bi:a]$normA,asetpts=PTS-STARTPTS[a$k]")
                labels.append("[v$k][a$k]")
                k++
            }
        }
        g.add("$labels" + "concat=n=$k:v=1:a=1[vo][ao]")
        return Graph(g.joinToString(";"), fp, total)
    }

    // ---------------- слово с затуханием ----------------

    private var fontFromAsset = false

    private fun loadFont(): Typeface = try {
        val t = Typeface.createFromAsset(assets, "Montserrat-ExtraBold.ttf")
        fontFromAsset = true
        t
    } catch (e: Exception) {
        fontFromAsset = false
        Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private fun renderWordFrames(word: String, dir: File): Int {
        dir.deleteRecursively()
        dir.mkdirs()
        val width = 1080
        val ch = (0.17 * 1920).toInt()
        val tf = loadFont()
        val probe = Paint(Paint.ANTI_ALIAS_FLAG)
        probe.typeface = tf
        probe.textSize = 100f
        val ref = probe.measureText("подсказует")
        var size = 100f * 0.625f * width / ref
        probe.textSize = size
        val tw = probe.measureText(word)
        if (tw > 0.92f * width) size *= 0.92f * width / tw
        val strokeW = maxOf(3, Math.round(width * 0.0105f)) * 2f
        val fm = Paint().apply { typeface = tf; textSize = size }.fontMetrics
        val baseOffset = -(fm.ascent + fm.descent) / 2f

        fun frameBytes(p: Float): ByteArray {
            val layer = Bitmap.createBitmap(width, ch, Bitmap.Config.ARGB_8888)
            val lc = Canvas(layer)
            val y = ch / 2f - p * ch * 0.10f + baseOffset
            val blurR = 1f + p * 22f
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf; textSize = size; textAlign = Paint.Align.CENTER; isFakeBoldText = !fontFromAsset
                style = Paint.Style.STROKE; strokeWidth = strokeW; strokeJoin = Paint.Join.ROUND; color = Color.BLACK
            }
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = tf; textSize = size; textAlign = Paint.Align.CENTER; isFakeBoldText = !fontFromAsset
                style = Paint.Style.FILL; color = Color.rgb(255, 224, 0)
            }
            if (p > 0f) {
                stroke.maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
                fill.maskFilter = BlurMaskFilter(blurR, BlurMaskFilter.Blur.NORMAL)
            }
            lc.drawText(word, width / 2f, y, stroke)
            lc.drawText(word, width / 2f, y, fill)
            val out = Bitmap.createBitmap(width, ch, Bitmap.Config.ARGB_8888)
            val a255 = (255 * Math.pow((1f - p).toDouble(), 1.3)).toInt().coerceIn(0, 255)
            val ap = Paint().apply { alpha = a255 }
            Canvas(out).drawBitmap(layer, 0f, 0f, ap)
            val bos = ByteArrayOutputStream()
            out.compress(Bitmap.CompressFormat.PNG, 100, bos)
            layer.recycle()
            out.recycle()
            return bos.toByteArray()
        }

        val hold = Math.round(1.8f * 30)
        val nd = Math.round(0.9f * 30)
        var idx = 0
        val holdBytes = frameBytes(0f)
        for (i in 0 until hold) { File(dir, String.format(Locale.US, "%04d.png", idx)).writeBytes(holdBytes); idx++ }
        for (i in 1..nd) {
            File(dir, String.format(Locale.US, "%04d.png", idx)).writeBytes(frameBytes(i.toFloat() / nd))
            idx++
        }
        return idx
    }

    // ---------------- монтаж ----------------

    private fun startMontage() {
        val src = clipFile
        if (src == null || !src.exists()) { mstatus.text = "Сначала выбери или скачай ролик"; return }
        if (montageBusy) return
        val word = wordInput.text.toString().trim()
        val useWord = swWord.isChecked && word.isNotEmpty()
        val blur = swBlur.isChecked
        val bannerRaw = File(filesDir, "banner.mp4").takeIf { it.exists() }
        montageBusy = true
        logView.text = ""
        refreshMontageButton()
        copyBtn.visibility = View.GONE
        mprogress.progress = 0
        mstatus.text = "Подготовка…"
        executor.execute {
            try {
                val bin = ffmpegBin()
                val info = probe(bin, src)
                if (!info.hasAudio) throw Exception("В ролике нет звука")
                val logLines = ArrayList<String>()
                val banner = if (bannerRaw != null) prepareBanner(bin) else null
                val binfo = if (banner != null) probe(bin, banner) else null
                if (bannerRaw != null) logLines.add("Баннер: " + probe(bin, bannerRaw).desc)
                if (banner != null && binfo != null && bannerLooksStatic(bin, banner, binfo.dur)) {
                    logLines.add("ВНИМАНИЕ: кадры баннера одинаковые, баннер не читается как видео")
                }
                if (binfo != null && !binfo.hasAudio) throw Exception("В баннере нет звука")
                val bd = binfo?.dur ?: 0.0
                val ch = (0.17 * 1920).toInt()
                val wy = (0.512 * 1920 - ch / 2.0).toInt()
                val wordDir = File(cacheDir, "word")
                if (useWord) {
                    main.post { mstatus.text = "Готовлю слово…" }
                    renderWordFrames(word, wordDir)
                }
                val gr = buildGraph(info.w, info.h, blur, useWord, wy, info.dur, bd, banner != null)
                val n = if (banner != null) gr.pts.size else 0
                val outDir = File(getExternalFilesDir(null), "ShortSaver").apply { mkdirs() }
                val name = "montage_${System.currentTimeMillis() / 1000}.mp4"
                val out = File(outDir, name)
                val args = ArrayList<String>()
                args.addAll(listOf("-v", "warning", "-stats", "-nostdin", "-y", "-i", src.absolutePath))
                if (useWord) args.addAll(listOf("-framerate", "30", "-i", File(wordDir, "%04d.png").absolutePath))
                for (i in 0 until n) { args.add("-i"); args.add(banner!!.absolutePath) }
                args.addAll(listOf("-filter_complex", gr.graph, "-map", "[vo]", "-map", "[ao]"))
                args.addAll(videoCodecArgs(bin))
                args.addAll(listOf("-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", out.absolutePath))
                main.post { mstatus.text = "Монтаж: 0%" }
                val warn = runFfmpeg(bin, args, gr.total)
                logLines.addAll(warn.takeLast(6))
                wordDir.deleteRecursively()
                val ok = try { exportToDownloads(out, name) } catch (e: Exception) { false }
                main.post {
                    montageBusy = false
                    refreshMontageButton()
                    mprogress.progress = 100
                    mstatus.text = if (ok) "Готово! Загрузки/ShortSaver/$name" else "Готово! Файл: ${out.absolutePath}"
                    if (swTags.isChecked) copyBtn.visibility = View.VISIBLE
                    logView.text = logLines.joinToString("\n")
                }
            } catch (e: Exception) {
                main.post {
                    montageBusy = false
                    refreshMontageButton()
                    mstatus.text = "Ошибка монтажа: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
    }
}
