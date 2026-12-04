package com.cse489.smartlandmarks.ui.add

data class FormErrors(
    val title: String? = null,
    val lat: String? = null,
    val lon: String? = null,
    val image: String? = null,
) {
    val isEmpty: Boolean get() = title == null && lat == null && lon == null && image == null
}

data class ValidLandmarkInput(val title: String, val lat: Double, val lon: Double)

object LandmarkFormValidator {
    const val MAX_TITLE_LENGTH = 120

    /** Accepts "23.75" and the comma-decimal "23,75" some keyboards produce. */
    fun parseCoordinate(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

    fun validate(title: String, lat: String, lon: String, hasImage: Boolean): Pair<ValidLandmarkInput?, FormErrors> {
        val cleanTitle = title.trim()
        val latValue = parseCoordinate(lat)
        val lonValue = parseCoordinate(lon)
        val errors = FormErrors(
            title = when {
                cleanTitle.isEmpty() -> "Enter a title"
                cleanTitle.length > MAX_TITLE_LENGTH -> "Keep the title under $MAX_TITLE_LENGTH characters"
                else -> null
            },
            lat = when {
                lat.isBlank() -> "Enter a latitude"
                latValue == null -> "Not a number"
                latValue !in -90.0..90.0 -> "Must be between -90 and 90"
                else -> null
            },
            lon = when {
                lon.isBlank() -> "Enter a longitude"
                lonValue == null -> "Not a number"
                lonValue !in -180.0..180.0 -> "Must be between -180 and 180"
                else -> null
            },
            image = if (hasImage) null else "Choose or take a photo",
        )
        val valid = if (errors.isEmpty) ValidLandmarkInput(cleanTitle, latValue!!, lonValue!!) else null
        return valid to errors
    }
}
