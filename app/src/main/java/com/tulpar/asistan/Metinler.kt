package com.tulpar.asistan

/** Kelimesi kelimesine okunması gereken metinler. Yapay zekâya ezberden yazdırılmaz. */
object Metinler {

    private val istiklal = listOf(
        "Korkma, sönmez bu şafaklarda yüzen al sancak;\nSönmeden yurdumun üstünde tüten en son ocak.\nO benim milletimin yıldızıdır, parlayacak;\nO benimdir, o benim milletimindir ancak.",
        "Çatma, kurban olayım, çehreni ey nazlı hilâl!\nKahraman ırkıma bir gül! Ne bu şiddet, bu celâl?\nSana olmaz dökülen kanlarımız sonra helâl.\nHakkıdır, Hakk'a tapan, milletimin istiklâl!",
        "Ben ezelden beridir hür yaşadım, hür yaşarım.\nHangi çılgın bana zincir vuracakmış? Şaşarım!\nKükremiş sel gibiyim, bendimi çiğner, aşarım.\nYırtarım dağları, enginlere sığmam, taşarım.",
        "Garbın âfâkını sarmışsa çelik zırhlı duvar,\nBenim iman dolu göğsüm gibi serhaddim var.\nUlusun, korkma! Nasıl böyle bir imanı boğar,\n\"Medeniyet!\" dediğin tek dişi kalmış canavar?",
        "Arkadaş! Yurduma alçakları uğratma, sakın.\nSiper et gövdeni, dursun bu hayâsızca akın.\nDoğacaktır sana va'dettiği günler Hakk'ın;\nKim bilir, belki yarın, belki yarından da yakın.",
        "Bastığın yerleri \"toprak!\" diyerek geçme, tanı:\nDüşün altındaki binlerce kefensiz yatanı.\nSen şehit oğlusun, incitme, yazıktır, atanı:\nVerme, dünyaları alsan da, bu cennet vatanı.",
        "Kim bu cennet vatanın uğruna olmaz ki feda?\nŞüheda fışkıracak toprağı sıksan, şüheda!\nCanı, cananı, bütün varımı alsın da Huda,\nEtmesin tek vatanımdan beni dünyada cüda.",
        "Ruhumun senden, İlâhî, şudur ancak emeli:\nDeğmesin mabedimin göğsüne namahrem eli.\nBu ezanlar, ki şehadetleri dinin temeli,\nEbedî yurdumun üstünde benim inlemeli.",
        "O zaman vecd ile bin secde eder, varsa, taşım,\nHer cerîhamdan, İlâhî, boşanıp kanlı yaşım,\nFışkırır ruh-ı mücerred gibi yerden na'şım;\nO zaman yükselerek arşa değer belki başım.",
        "Dalgalan sen de şafaklar gibi ey şanlı hilâl!\nOlsun artık dökülen kanlarımın hepsi helâl.\nEbediyen sana yok, ırkıma yok izmihlâl:\nHakkıdır, hür yaşamış, bayrağımın hürriyet;\nHakkıdır, Hakk'a tapan, milletimin istiklâl!")

    private val siralar = listOf("birinci", "ikinci", "üçüncü", "dördüncü", "beşinci",
        "altıncı", "yedinci", "sekizinci", "dokuzuncu", "onuncu")

    /** "İstiklal Marşı'nı oku", "İstiklal Marşı üçüncü kıta" gibi istekler. */
    fun bul(s: String): Yanit? {
        if (!Regex("ist[iı]kl[aâ]l marşı").containsMatchIn(s) || !Regex("oku|kıta|söyle|sözleri").containsMatchIn(s)) return null
        if (Regex("kim|ne zaman|kaç kıta|anlam|açıkla").containsMatchIn(s)) return null
        var sira = siralar.indexOfFirst { s.contains("$it kıta") }
        if (sira < 0) sira = (Regex("(\\d+)\\. ?kıta").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0) - 1
        val metin = istiklal.getOrNull(sira) ?: istiklal.joinToString("\n\n")
        return Yanit(metin, "Telefonda kayıtlı metin. Mehmet Âkif Ersoy, 1921",
            listOf(Kaynak("Resmi metin (Dışişleri Bakanlığı)",
                "https://www.mfa.gov.tr/site_media/html/istiklalmarsi_metin.pdf")))
    }
}
