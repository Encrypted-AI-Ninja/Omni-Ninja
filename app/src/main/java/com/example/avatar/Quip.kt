package com.example.avatar

import androidx.annotation.RawRes
import com.example.R

/** What the ninja says without any voice service: ready-made sounds, with a timeline for his mouth. */
@Suppress("EnumEntryName") // The timelines know them by these names.
enum class Quip(@param:RawRes val sound: Int, val words: String) {
    hello(R.raw.quip_hello, "Omni Ninja, reporting for paperwork."),
    hold(R.raw.quip_hold, "Hold music? I was trained for this."),
    print(R.raw.quip_print, "I don't read the fine print. The fine print reads me."),
    rocks(R.raw.quip_rocks, "Kick rocks? Say less. I'm gone."),
    form(R.raw.quip_form, "Form 47 B? What in the dee-nut is that?"),
    water(R.raw.quip_water, "Two minutes. Drink some water. I'll guard the door."),
    pushups(R.raw.quip_pushups, "Push-ups on your space bar. You're welcome."),
    cage(R.raw.quip_cage, "Cage thirteen? Cozy. The Wi-Fi is garbage."),
    boom(R.raw.quip_boom, "Bada bing, bada boom. Done."),
    bug(R.raw.quip_bug, "That's a flaminga. Somebody hit it with a shoe."),
    breathe(R.raw.quip_breathe, "Breathe. One thing at a time. I've got the rest."),
    scarf(R.raw.quip_scarf, "Hey! Watch the scarf."),
}
