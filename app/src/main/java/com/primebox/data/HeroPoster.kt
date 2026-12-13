package com.primebox.data

/** Picks the biggest version of a poster the image host offers, for the hero. */
object HeroPoster {
    fun sharp(url: String?): String? {
        if (url.isNullOrBlank()) return url
        var u = url
        // TMDB: /t/p/w185/..., /w342/, /w500/ -> w780 / original is the sharpest
        u = Regex("(image\\.tmdb\\.org/t/p/)(w\\d+|h\\d+)(/)").replace(u) { "${it.groupValues[1]}w1280${it.groupValues[3]}" }
        // Cinemeta / metahub
        u = u.replace("/poster/small/", "/poster/large/").replace("/poster/medium/", "/poster/large/")
        u = u.replace("/background/small/", "/background/large/").replace("/background/medium/", "/background/large/")
        // Amazon-style size suffixes
        u = Regex("\\._V1_[A-Za-z0-9,_]*\\.").replace(u, "._V1_.")
        return u
    }
}
