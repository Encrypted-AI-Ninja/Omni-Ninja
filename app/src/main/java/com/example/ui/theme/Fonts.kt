package com.example.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.R

// Free fonts (SIL Open Font License). Their licences ship with the app, in assets/licenses.
val Rajdhani = FontFamily(Font(R.font.rajdhani_bold, FontWeight.Bold))
val Orbitron = FontFamily(Font(R.font.orbitron_bold, FontWeight.Bold))
val RobotoCondensed =
    FontFamily(
        Font(R.font.roboto_condensed_regular, FontWeight.Normal),
        Font(R.font.roboto_condensed_bold, FontWeight.Bold),
    )

/** Made for people who have trouble reading: no two letters look alike. */
val Atkinson =
    FontFamily(
        Font(R.font.atkinson_regular, FontWeight.Medium),
        Font(R.font.atkinson_bold, FontWeight.Bold),
    )
val Inconsolata =
    FontFamily(
        Font(R.font.inconsolata_medium, FontWeight.Medium),
        Font(R.font.inconsolata_bold, FontWeight.Bold),
    )
