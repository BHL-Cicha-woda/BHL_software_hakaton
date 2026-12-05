package pl.krykom.proto

/** Template codes travel as numbers; labels are shown in the reader's language. */
object Templates {
    const val SOS = 0
    const val SAFE = 1
    const val NEED_HELP = 2
    const val CANNOT_EVACUATE = 3
    const val NEED_MEDS = 4
    const val CAN_SHARE = 5
    const val EVACUATION = 10
    const val WATER_POINT = 11
    const val CHARGING_POINT = 12
    const val ROAD_HAZARD = 13

    private val labels = mapOf(
        SOS to Triple("SOS – potrzebuję natychmiastowej pomocy", "SOS – I need immediate help", "SOS – потрібна негайна допомога"),
        SAFE to Triple("Jestem bezpieczny", "I am safe", "Я в безпеці"),
        NEED_HELP to Triple("Potrzebuję pomocy", "I need help", "Потрібна допомога"),
        CANNOT_EVACUATE to Triple("Nie mogę się ewakuować", "I cannot evacuate", "Не можу евакуюватися"),
        NEED_MEDS to Triple("Potrzebuję leków", "I need medicine", "Потрібні ліки"),
        CAN_SHARE to Triple("Mam wodę/prąd do podzielenia się", "I can share water/power", "Маю воду/струм, можу поділитися"),
        EVACUATION to Triple("Ewakuacja", "Evacuation", "Евакуація"),
        WATER_POINT to Triple("Punkt wody", "Water point", "Пункт води"),
        CHARGING_POINT to Triple("Punkt ładowania", "Charging point", "Пункт зарядки"),
        ROAD_HAZARD to Triple("Zagrożenie na drodze", "Road hazard", "Небезпека на дорозі"),
    )

    val residentResponses = listOf(SAFE, NEED_HELP, CANNOT_EVACUATE)
    val staffTemplates = listOf(EVACUATION, WATER_POINT, CHARGING_POINT, ROAD_HAZARD)

    fun label(code: Int, lang: String = "pl"): String {
        val t = labels[code] ?: return "#%02d".format(code)
        return when (lang) { "en" -> t.second; "uk" -> t.third; else -> t.first }
    }

    /** Priority a resident template report gets. */
    fun priorityOf(code: Int): Int = when (code) {
        SOS, NEED_HELP, CANNOT_EVACUATE -> Priority.SOS
        NEED_MEDS -> Priority.URGENT
        else -> Priority.STATUS
    }

    fun needsReaction(code: Int) = code == SOS || code == NEED_HELP || code == CANNOT_EVACUATE || code == NEED_MEDS
}
