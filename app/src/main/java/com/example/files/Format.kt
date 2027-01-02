package com.example.files

/** The drawers that files are sorted into. They never mix. */
enum class FileKind { Screenshots, Photos, Videos, Audio, Documents, Archives, Other }

/**
 * What a file really is.
 *
 * @property label how it is called in a sentence
 * @property extensions all endings that are honest for it. A copy with a wrong one gets the first
 * @property isLoose many kinds of files begin like this one, so an ending that nobody knows is no lie
 */
enum class Format(val kind: FileKind, val label: String, vararg val extensions: String, val isLoose: Boolean = false) {
    Png(FileKind.Photos, "a PNG picture", "png"),
    Jpeg(FileKind.Photos, "a JPEG picture", "jpg", "jpeg", "jpe", "jfif"),
    Gif(FileKind.Photos, "a GIF picture", "gif"),
    WebP(FileKind.Photos, "a WebP picture", "webp"),
    Heic(FileKind.Photos, "a HEIC picture", "heic", "heif", "hif"),
    Avif(FileKind.Photos, "an AVIF picture", "avif"),
    Bmp(FileKind.Photos, "a BMP picture", "bmp", "dib"),
    Tiff(FileKind.Photos, "a TIFF picture", "tif", "tiff", "dng", isLoose = true),
    Svg(FileKind.Photos, "an SVG drawing", "svg"),

    Mp4(FileKind.Videos, "an MP4 video", "mp4", "m4v"),
    Mov(FileKind.Videos, "a MOV video", "mov", "qt"),
    ThreeGp(FileKind.Videos, "a 3GP video", "3gp", "3g2", "3gpp"),
    Matroska(FileKind.Videos, "an MKV video", "mkv", "mk3d"),
    WebM(FileKind.Videos, "a WebM video", "webm"),
    Avi(FileKind.Videos, "an AVI video", "avi"),

    Wav(FileKind.Audio, "a WAV sound", "wav", "wave"),
    Mp3(FileKind.Audio, "an MP3 sound", "mp3"),
    M4a(FileKind.Audio, "an M4A sound", "m4a", "m4b", "m4r"),
    Ogg(FileKind.Audio, "an OGG sound", "ogg", "oga", "opus"),
    Flac(FileKind.Audio, "a FLAC sound", "flac"),
    Aac(FileKind.Audio, "an AAC sound", "aac"),
    Amr(FileKind.Audio, "an AMR recording", "amr"),
    Midi(FileKind.Audio, "a MIDI song", "mid", "midi"),

    Pdf(FileKind.Documents, "a PDF", "pdf"),
    Docx(FileKind.Documents, "a DOCX document", "docx", "docm", "dotx"),
    Xlsx(FileKind.Documents, "an XLSX table", "xlsx", "xlsm", "xltx"),
    Pptx(FileKind.Documents, "a PPTX presentation", "pptx", "pptm", "ppsx", "potx"),
    Odt(FileKind.Documents, "an ODT document", "odt", "ott"),
    Ods(FileKind.Documents, "an ODS table", "ods"),
    Odp(FileKind.Documents, "an ODP presentation", "odp"),
    Epub(FileKind.Documents, "an EPUB book", "epub"),
    OldOffice(FileKind.Documents, "an older office document", "doc", "xls", "ppt", "msg", isLoose = true),
    Rtf(FileKind.Documents, "an RTF document", "rtf"),
    Html(FileKind.Documents, "a web page", "html", "htm", "xhtml", "mht", "mhtml", isLoose = true),
    Json(FileKind.Documents, "a JSON file", "json", isLoose = true),
    Csv(FileKind.Documents, "a table of plain text", "csv", "tsv", isLoose = true),
    Text(FileKind.Documents, "plain text", "txt", "text", "md", "log", isLoose = true),

    Zip(FileKind.Archives, "a ZIP archive", "zip", isLoose = true),
    Apk(FileKind.Archives, "an Android app", "apk"),
    SevenZip(FileKind.Archives, "a 7Z archive", "7z"),
    Rar(FileKind.Archives, "a RAR archive", "rar"),
    Gzip(FileKind.Archives, "a GZ archive", "gz", "tgz", isLoose = true),
    Tar(FileKind.Archives, "a TAR archive", "tar"),
    ;

    /** These are zips with something particular inside. */
    val isZip get() = this in ZIPS

    val isText get() = this in TEXTS

    companion object {
        private val ZIPS = setOf(Docx, Xlsx, Pptx, Odt, Ods, Odp, Epub, Zip, Apk)
        private val TEXTS = setOf(Html, Json, Csv, Text, Svg)

        /** Whose ending this is. Null if nobody in here knows it. */
        fun claimedBy(extension: String): Format? = entries.find { extension.lowercase() in it.extensions }
    }
}

/** The ending without its dot. Empty if there is none: in "Invoice No. 5" it is only a dot. */
internal fun extensionOf(name: String): String =
    name.substringAfterLast('.', "").takeIf { it.length in 1..10 && name.length > it.length + 1 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' } && !it.all(Char::isDigit) }.orEmpty()
