import re

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'r') as f:
    content = f.read()

replacement_bodily = """    private fun playBodilyNoise() {
        val normalNoises = listOf("*Burp*", "*Poot*", "*Loud Flatulence*", "*Excuse me*")
        val naughtyNoises = listOf("*Massive Belch*", "*Wet Fart*", "*Rip-roaring Flatulence*", "Oops, I sharted", "Smell that?", "I blame the dog")
        
        val noise = if (naughtyModeEnabled) (normalNoises + naughtyNoises).random() else normalNoises.random()
        Toast.makeText(this, "Ninja: $noise", Toast.LENGTH_SHORT).show()
        tts.speak(noise, TextToSpeech.QUEUE_FLUSH, null, null)
    }

    private fun playGibberish() {
        val normalGibberish = listOf("Blah blee bloo", "Yabba dabba dooo", "Shing shing ninja", "Waka waka eh eh")
        val naughtyGibberish = listOf("Kick Rocks", "Twat Smellers", "Flipping the bean", "Up yours, buddy", "Bite me", "Eat my shorts")
        
        val phrase = if (naughtyModeEnabled) (normalGibberish + naughtyGibberish).random() else normalGibberish.random()
        tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, null)
    }"""

content = re.sub(r'    private fun playBodilyNoise\(\)\s*\{.*?(?=    private fun playBeatbox)', replacement_bodily + "\n\n", content, flags=re.DOTALL)

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'w') as f:
    f.write(content)
