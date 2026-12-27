package com.tulpar.asistan

/** İnternetsiz ilk yardım ve hayatta kalma notları. Genel bilgidir, eğitim yerine geçmez. */
object Rehber {

    private val konular = listOf(
        Regex("nefes almıyor|kalp|bayıl|bilinci") to
            "Hemen 1 1 2'yi ara. Kişi tepkisiz ve normal nefes almıyorsa göğsünün ortasına iki elinle, " +
            "dakikada 100 ile 120 kez, 5 santim kadar bastır. Yardım gelene kadar bırakma.",
        Regex("kanama|kanıyor|kesik") to
            "Yaraya temiz bir bezle sıkıca ve ara vermeden bastır. Bez ıslanırsa kaldırma, üstüne ekle. " +
            "Kanama çoksa 1 1 2'yi ara. Kol veya bacakta durmayan ağır kanamada yaranın üstünden turnike uygula.",
        Regex("yanık|yandı|yaktım") to
            "Yanığı en az 20 dakika serin akan suyla soğut. Buz, yağ veya diş macunu sürme, kabarcık patlatma. " +
            "Büyük ya da yüz, el veya genital bölgedeki yanıkta 1 1 2'yi ara.",
        Regex("yılan") to
            "1 1 2'yi ara. Sakin ol ve ısırılan yeri hareket ettirme. Yüzük ve saati çıkar. " +
            "Yarayı kesme, emme, turnike ve buz uygulama.",
        Regex("üşü|soğuk|donuyor|hipotermi") to
            "Rüzgârdan ve ıslaklıktan uzaklaş. Islak giysileri kuru olanla değiştir, başını ve gövdeni ört, " +
            "yerden yalıtım yap. Alkol içme, uzuvları ovma. Titreme durur ya da bilinç bulanırsa bu acildir.",
        Regex("sıcak çarp|güneş çarp|çok sıcak") to
            "Gölgeye geç, giysileri gevşet, suyla ıslatıp yelpazele. Bilinç bulanıksa 1 1 2'yi ara. " +
            "Bilinci kapalı birine su içirme.",
        Regex("(^| )su( |yu |suz)|susuz|içme suyu") to
            "Deniz suyu ve idrar içme. Yağmur suyu topla. Dere ya da göl suyunu en az bir dakika, " +
            "yüksek yerde üç dakika kaynat. Gölgede kal ve terlemeni azalt.",
        Regex("kayboldum|mahsur|ıssız|kurtul") to
            "Dur ve sakin düşün. Güvenliyse olduğun yerde kal. Telefonun çekiyorsa 1 1 2'yi ara ve pili koru. " +
            "Açık alana büyük bir işaret yap. Düdük ya da ışıkla üçer kez sinyal ver. Önce barınak ve su bul.",
        Regex("ateş yak") to
            "Rüzgârdan korunan, kuru ot ve daldan uzak bir yer seç. İnce çıradan kalına doğru ilerle. " +
            "Kapalı yerde yakma, zehirlenirsin. Ayrılırken tamamen söndür.",
        Regex("mantar|yenir|yiyecek") to
            "Tanımadığın mantar, bitki ve meyveyi yeme. Susuzsan yemek yemeyi azalt, önce su bul."
    )

    fun bul(soru: String): String? = konular.firstOrNull { it.first.containsMatchIn(soru) }?.second
}
