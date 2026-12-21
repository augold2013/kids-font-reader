package com.kidsreader.app.core.text

/** 一个英文单词的美式/英式 IPA（不含两侧斜杠）。 */
data class IpaPair(val us: String, val uk: String) {
    fun forAccent(accent: com.kidsreader.app.core.model.IpaAccent): String =
        if (accent == com.kidsreader.app.core.model.IpaAccent.BRITISH) uk else us
}

/**
 * 内置常见词 IPA 兜底词典（儿童阅读高频词）。
 *
 * 主力来源仍是模型按所选口音返回的 readings；当模型漏给某个字库外单词时，
 * 用这里的常见词结果兜底，避免出现空标注。未收录的单词不猜测、不显示错误音标。
 */
object IpaDictionary {

    private fun p(us: String, uk: String) = IpaPair(us, uk)

    val ENTRIES: Map<String, IpaPair> = mapOf(
        // 动物
        "cat" to p("kæt", "kæt"),
        "dog" to p("dɔɡ", "dɒɡ"),
        "bird" to p("bɜːrd", "bɜːd"),
        "fish" to p("fɪʃ", "fɪʃ"),
        "frog" to p("frɔɡ", "frɒɡ"),
        "duck" to p("dʌk", "dʌk"),
        "pig" to p("pɪɡ", "pɪɡ"),
        "cow" to p("kaʊ", "kaʊ"),
        "horse" to p("hɔːrs", "hɔːs"),
        "sheep" to p("ʃiːp", "ʃiːp"),
        "rabbit" to p("ˈræb.ɪt", "ˈræb.ɪt"),
        "monkey" to p("ˈmʌŋ.ki", "ˈmʌŋ.ki"),
        "elephant" to p("ˈel.ə.fənt", "ˈel.ɪ.fənt"),
        "tiger" to p("ˈtaɪ.ɡɚ", "ˈtaɪ.ɡər"),
        "lion" to p("ˈlaɪ.ən", "ˈlaɪ.ən"),
        "panda" to p("ˈpæn.də", "ˈpæn.də"),
        "bear" to p("ber", "beər"),
        "mouse" to p("maʊs", "maʊs"),
        "butterfly" to p("ˈbʌt.ɚ.flaɪ", "ˈbʌt.ə.flaɪ"),

        // 自然
        "flower" to p("ˈflaʊ.ɚ", "ˈflaʊ.ər"),
        "tree" to p("triː", "triː"),
        "grass" to p("ɡræs", "ɡrɑːs"),
        "sun" to p("sʌn", "sʌn"),
        "moon" to p("muːn", "muːn"),
        "star" to p("stɑːr", "stɑːr"),
        "sky" to p("skaɪ", "skaɪ"),
        "cloud" to p("klaʊd", "klaʊd"),
        "rain" to p("reɪn", "reɪn"),
        "snow" to p("snoʊ", "snəʊ"),
        "wind" to p("wɪnd", "wɪnd"),
        "water" to p("ˈwɔː.t̬ɚ", "ˈwɔː.tər"),
        "river" to p("ˈrɪv.ɚ", "ˈrɪv.ər"),
        "sea" to p("siː", "siː"),
        "mountain" to p("ˈmaʊn.tən", "ˈmaʊn.tɪn"),

        // 校园
        "school" to p("skuːl", "skuːl"),
        "teacher" to p("ˈtiː.tʃɚ", "ˈtiː.tʃər"),
        "student" to p("ˈstuː.dənt", "ˈstjuː.dənt"),
        "book" to p("bʊk", "bʊk"),
        "pencil" to p("ˈpen.səl", "ˈpen.səl"),
        "paper" to p("ˈpeɪ.pɚ", "ˈpeɪ.pər"),
        "desk" to p("desk", "desk"),
        "chair" to p("tʃer", "tʃeər"),
        "bag" to p("bæɡ", "bæɡ"),
        "hat" to p("hæt", "hæt"),
        "ruler" to p("ˈruː.lɚ", "ˈruː.lər"),
        "eraser" to p("ɪˈreɪ.sɚ", "ɪˈreɪ.zər"),
        "crayon" to p("ˈkreɪ.ɑːn", "ˈkreɪ.ən"),

        // 家庭与情绪
        "friend" to p("frend", "frend"),
        "family" to p("ˈfæm.əl.i", "ˈfæm.əl.i"),
        "mother" to p("ˈmʌð.ɚ", "ˈmʌð.ər"),
        "father" to p("ˈfɑː.ðɚ", "ˈfɑː.ðər"),
        "sister" to p("ˈsɪs.tɚ", "ˈsɪs.tər"),
        "brother" to p("ˈbrʌð.ɚ", "ˈbrʌð.ər"),
        "baby" to p("ˈbeɪ.bi", "ˈbeɪ.bi"),
        "happy" to p("ˈhæp.i", "ˈhæp.i"),
        "sad" to p("sæd", "sæd"),
        "angry" to p("ˈæŋ.ɡri", "ˈæŋ.ɡri"),
        "hungry" to p("ˈhʌŋ.ɡri", "ˈhʌŋ.ɡri"),
        "thirsty" to p("ˈθɜːr.sti", "ˈθɜː.sti"),
        "tired" to p("ˈtaɪrd", "ˈtaɪəd"),

        // 大小与颜色
        "big" to p("bɪɡ", "bɪɡ"),
        "small" to p("smɔːl", "smɔːl"),
        "red" to p("red", "red"),
        "blue" to p("bluː", "bluː"),
        "green" to p("ɡriːn", "ɡriːn"),
        "yellow" to p("ˈjel.oʊ", "ˈjel.əʊ"),
        "orange" to p("ˈɔːr.ɪndʒ", "ˈɒr.ɪndʒ"),
        "purple" to p("ˈpɜːr.pəl", "ˈpɜː.pəl"),
        "black" to p("blæk", "blæk"),
        "white" to p("waɪt", "waɪt"),
        "pink" to p("pɪŋk", "pɪŋk"),
        "brown" to p("braʊn", "braʊn"),

        // 数字
        "one" to p("wʌn", "wʌn"),
        "two" to p("tuː", "tuː"),
        "three" to p("θriː", "θriː"),
        "four" to p("fɔːr", "fɔː"),
        "five" to p("faɪv", "faɪv"),
        "six" to p("sɪks", "sɪks"),
        "seven" to p("ˈsev.ən", "ˈsev.ən"),
        "eight" to p("eɪt", "eɪt"),
        "nine" to p("naɪn", "naɪn"),
        "ten" to p("ten", "ten"),

        // 动作
        "run" to p("rʌn", "rʌn"),
        "ran" to p("ræn", "ræn"),
        "jump" to p("dʒʌmp", "dʒʌmp"),
        "walk" to p("wɑːk", "wɔːk"),
        "play" to p("pleɪ", "pleɪ"),
        "sing" to p("sɪŋ", "sɪŋ"),
        "dance" to p("dæns", "dɑːns"),
        "swim" to p("swɪm", "swɪm"),
        "read" to p("riːd", "riːd"),
        "write" to p("raɪt", "raɪt"),
        "draw" to p("drɔː", "drɔː"),
        "eat" to p("iːt", "iːt"),
        "drink" to p("drɪŋk", "drɪŋk"),
        "sleep" to p("sliːp", "sliːp"),
        "smile" to p("smaɪl", "smaɪl"),
        "laugh" to p("læf", "lɑːf"),
        "cry" to p("kraɪ", "kraɪ"),
        "love" to p("lʌv", "lʌv"),
        "like" to p("laɪk", "laɪk"),
        "stand" to p("stænd", "stænd"),
        "sit" to p("sɪt", "sɪt"),
        "hear" to p("hɪr", "hɪər"),
        "see" to p("siː", "siː"),
        "look" to p("lʊk", "lʊk"),
        "help" to p("help", "help"),
        "clean" to p("kliːn", "kliːn"),
        "wash" to p("wɑːʃ", "wɒʃ"),
        "cook" to p("kʊk", "kʊk"),
        "drive" to p("draɪv", "draɪv"),
        "ride" to p("raɪd", "raɪd"),
        "fly" to p("flaɪ", "flaɪ"),
        "find" to p("faɪnd", "faɪnd"),
        "give" to p("ɡɪv", "ɡɪv"),
        "take" to p("teɪk", "teɪk"),
        "make" to p("meɪk", "meɪk"),
        "come" to p("kʌm", "kʌm"),
        "go" to p("ɡoʊ", "ɡəʊ"),

        // 形容词
        "good" to p("ɡʊd", "ɡʊd"),
        "nice" to p("naɪs", "naɪs"),
        "new" to p("nuː", "njuː"),
        "old" to p("oʊld", "əʊld"),
        "hot" to p("hɑːt", "hɒt"),
        "cold" to p("koʊld", "kəʊld"),
        "warm" to p("wɔːrm", "wɔːm"),
        "cool" to p("kuːl", "kuːl"),

        // 时间与季节
        "today" to p("təˈdeɪ", "təˈdeɪ"),
        "tomorrow" to p("təˈmɑːr.oʊ", "təˈmɒr.əʊ"),
        "morning" to p("ˈmɔːr.nɪŋ", "ˈmɔː.nɪŋ"),
        "afternoon" to p("ˌæf.tɚˈnuːn", "ˌɑːf.təˈnuːn"),
        "evening" to p("ˈiːv.nɪŋ", "ˈiːv.nɪŋ"),
        "night" to p("naɪt", "naɪt"),
        "spring" to p("sprɪŋ", "sprɪŋ"),
        "summer" to p("ˈsʌm.ɚ", "ˈsʌm.ər"),
        "autumn" to p("ˈɔː.t̬əm", "ˈɔː.təm"),
        "winter" to p("ˈwɪn.t̬ɚ", "ˈwɪn.tər"),
        "birthday" to p("ˈbɜːrθ.deɪ", "ˈbɜːθ.deɪ"),

        // 地点与交通
        "garden" to p("ˈɡɑːr.dən", "ˈɡɑː.dən"),
        "park" to p("pɑːrk", "pɑːk"),
        "home" to p("hoʊm", "həʊm"),
        "city" to p("ˈsɪt̬.i", "ˈsɪt.i"),
        "car" to p("kɑːr", "kɑː"),
        "bus" to p("bʌs", "bʌs"),
        "bike" to p("baɪk", "baɪk"),
        "train" to p("treɪn", "treɪn"),
        "plane" to p("pleɪn", "pleɪn"),
        "boat" to p("boʊt", "bəʊt"),

        // 食物与玩具
        "apple" to p("ˈæp.əl", "ˈæp.əl"),
        "banana" to p("bəˈnæn.ə", "bəˈnɑː.nə"),
        "tomato" to p("təˈmeɪ.toʊ", "təˈmɑː.təʊ"),
        "potato" to p("pəˈteɪ.toʊ", "pəˈteɪ.təʊ"),
        "fruit" to p("fruːt", "fruːt"),
        "vegetable" to p("ˈvedʒ.tə.bəl", "ˈvedʒ.tə.bəl"),
        "breakfast" to p("ˈbrek.fəst", "ˈbrek.fəst"),
        "lunch" to p("lʌntʃ", "lʌntʃ"),
        "dinner" to p("ˈdɪn.ɚ", "ˈdɪn.ər"),
        "cake" to p("keɪk", "keɪk"),
        "milk" to p("mɪlk", "mɪlk"),
        "bread" to p("bred", "bred"),
        "egg" to p("eɡ", "eɡ"),
        "rice" to p("raɪs", "raɪs"),
        "noodle" to p("ˈnuː.dəl", "ˈnuː.dəl"),
        "present" to p("ˈprez.ənt", "ˈprez.ənt"),
        "toy" to p("tɔɪ", "tɔɪ"),
        "ball" to p("bɔːl", "bɔːl"),
        "doll" to p("dɑːl", "dɒl"),
        "kite" to p("kaɪt", "kaɪt"),

        // 礼貌用语
        "hello" to p("həˈloʊ", "həˈləʊ"),
        "goodbye" to p("ˌɡʊdˈbaɪ", "ˌɡʊdˈbaɪ"),
        "please" to p("pliːz", "pliːz"),
        "sorry" to p("ˈsɑːr.i", "ˈsɒr.i"),
        "welcome" to p("ˈwel.kəm", "ˈwel.kəm"),
    )
}
