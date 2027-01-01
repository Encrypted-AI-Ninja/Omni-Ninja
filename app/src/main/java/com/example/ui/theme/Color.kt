package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

// Frosted Glass Theme Palette (Vibrant Orange & Amber Accent, Slate/Glass base)
val CyberCyan = Color(0xFFF97316)       // Glass Orange (Primary brand color)
val CyberCrimson = Color(0xFFF43F5E)    // Glass Rose (High-stakes override / Biometrics)
val CarbonBlack = Color(0xFF0F0F12)     // Glass Background (Deep rich black background)
val SlateGrey = Color(0x12FFFFFF)       // Glass Card Bg (Translucent white, 7% opacity)
val OffWhite = Color(0xFFF1F5F9)        // Slate 100 (High contrast text)
val MutedSlate = Color(0xFF94A3B8)      // Slate 400 (Medium contrast text)
val SuccessGreen = Color(0xFF4ADE80)    // Glass Green (Active/Stable Vibe)
val WarningOrange = Color(0xFFFBBF24)   // Glass Amber (Markets / Level / Alerts)

// The glass card look without the see-through, for dialogs that open on top of other text.
val DialogGrey = SlateGrey.compositeOver(CarbonBlack)
