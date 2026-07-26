import re

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'r') as f:
    content = f.read()

replacement_bodily_loop = """        // Bodily Noises Loop
        serviceScope.launch {
            while (isActive) {
                var delayMs = (10000L..30000L).random() - (bodilyNoiseFrequency * 10000L).toLong()
                if (naughtyModeEnabled) delayMs /= 2
                delay(delayMs.coerceAtLeast(2000L))
                if (bodilyNoisesEnabled) {
                    playBodilyNoise()
                }
            }
        }"""

replacement_gibberish_loop = """        // Gibberish Loop
        serviceScope.launch {
            while (isActive) {
                var delayMs = (12000L..35000L).random() - (gibberishFrequency * 10000L).toLong()
                if (naughtyModeEnabled) delayMs /= 2
                delay(delayMs.coerceAtLeast(3000L))
                if (gibberishEnabled) {
                    playGibberish()
                }
            }
        }"""

content = re.sub(r'\s*// Bodily Noises Loop.*?playBodilyNoise\(\)\s*\}\s*\}\s*\}', replacement_bodily_loop, content, flags=re.DOTALL)
content = re.sub(r'\s*// Gibberish Loop.*?playGibberish\(\)\s*\}\s*\}\s*\}', replacement_gibberish_loop, content, flags=re.DOTALL)

with open('app/src/main/java/com/example/NinjaOverlayService.kt', 'w') as f:
    f.write(content)
