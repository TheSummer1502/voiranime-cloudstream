version = 3

dependencies {
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    compileOnly("org.jspecify:jspecify:1.0.0")
}

cloudstream {
    description = "VoirAnime (VF & VOSTFR) avec auto-résolution via voirindex.com"
    authors = listOf("TheSummer1502")
    status = 1
    tvTypes = listOf("Anime", "AnimeMovie")
    language = "fr"
    iconUrl = "https://www.google.com/s2/favicons?domain=voiranime.cx&sz=128"
    isCrossPlatform = false
}
