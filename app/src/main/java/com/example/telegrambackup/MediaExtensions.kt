package com.example.telegrambackup

/**
 * ইউজারের দেওয়া তালিকা অনুযায়ী কোন কোন ফাইল এক্সটেনশন ব্যাকআপ হবে তা এখানে ঠিক করা আছে।
 * এর বাইরে অন্য যেকোনো এক্সটেনশন (txt, pdf, apk, অন্য অ্যাপের কনফিগ ফাইল ইত্যাদি) এমনিতেই বাদ পড়বে,
 * কারণ শুধু এই তালিকায় থাকা এক্সটেনশনগুলোকেই ব্যাকআপের জন্য বিবেচনা করা হয় (whitelist পদ্ধতি)।
 */
object MediaExtensions {

    val IMAGE: Set<String> = setOf(
        "jpg", "jpeg", "jpe", "jif", "jfif", "jfi", "png", "apng", "gif", "webp", "bmp", "dib",
        "heic", "heif", "heics", "heifs", "avif", "avifs", "jxl", "tif", "tiff", "svg", "svgz",
        "ico", "icns", "raw", "dng", "cr2", "cr3", "nef", "nrw", "arw", "srf", "sr2", "raf", "rw2",
        "orf", "pef", "3fr", "fff", "iiq", "k25", "kdc", "mos", "mrw", "rwl", "x3f", "bay", "cap",
        "eip", "erf", "gpr", "mef", "mdc", "obm", "qtk", "r3d", "dcr", "psd", "psb", "ai", "eps",
        "indd", "cdr", "cmx", "emf", "wmf", "exr", "hdr", "iff", "pbm", "pgm", "ppm", "pnm", "pfm",
        "pcx", "tga", "icb", "vda", "vst", "dds", "ktx", "ktx2", "pvr", "astc", "bpg", "fits", "fax",
        "djvu", "djv", "jng", "mng"
    )

    // ভিডিও আর অডিও — ইউজারের দেওয়া দুটো তালিকাই একই, তাই একসাথে রাখা হলো
    val VIDEO_AUDIO: Set<String> = setOf(
        "mp4", "m4v", "mkv", "avi", "mov", "qt", "3gp", "3gpp", "3g2", "3gpp2", "webm", "wmv",
        "asf", "flv", "f4v", "f4p", "f4a", "f4b", "mpeg", "mpg", "mpe", "m1v", "m2v", "mpv", "mp2v",
        "m2p", "m2ts", "mts", "ts", "m2t", "trp", "tp", "vob", "evo", "ogv", "ogg", "divx", "xvid",
        "rm", "rmvb", "amv", "mtv", "nsv", "drc", "yuv", "y4m", "h264", "264", "avc", "h265", "265",
        "hevc", "av1", "ivf", "vp8", "vp9", "mxf", "gxf", "m4p", "mj2", "mjp2", "braw", "insv",
        "lrv", "mod", "tod", "rec", "dvr", "strm", "m3u8", "m3u"
    )

    // নির্দিষ্ট এই এক্সটেনশনগুলো টাইপ নির্বিশেষে সবসময় ব্যাকআপ হবে
    val ALWAYS: Set<String> = setOf("playit", "private")

    private val ALL: Set<String> by lazy { IMAGE + VIDEO_AUDIO + ALWAYS }

    /** ফাইলের নাম থেকে এক্সটেনশন বের করে ছোট হাতের অক্ষরে ফেরত দেয় (ডট ছাড়া) */
    fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase()

    /** এই এক্সটেনশনটা ডিফল্ট ব্যাকআপ-তালিকায় আছে কিনা */
    fun isBackupEligible(fileName: String): Boolean {
        val ext = extensionOf(fileName)
        if (ext.isEmpty()) return false
        return ext in ALL
    }
}
