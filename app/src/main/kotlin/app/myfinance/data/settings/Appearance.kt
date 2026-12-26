package app.myfinance.data.settings

/** The colours of the app, as chosen in Settings. */
enum class Appearance {
    LIGHT,
    DARK,

    /** Whichever of the two the phone is in, also when it changes by itself in the evening. */
    PHONE;

    companion object {
        /** The one saved under [name]. The app goes by the phone until something is chosen, and where the name means nothing to it. */
        fun of(name: String?): Appearance = entries.firstOrNull { it.name == name } ?: PHONE
    }
}
