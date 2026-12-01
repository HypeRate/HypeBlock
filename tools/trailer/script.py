"""Voice-over lines of the trailer: (id, clip, clip-local start in seconds, English, German).

Start times refer to the clips in render.py; mix.py places each recorded line there.
"""
import render

D, B = render.DOOR_OPEN, render.BRIDGE_OPEN
L = render.LOGO_START

LINES = [
    ("v01", "intro", 0.9, "Every game has a pulse.",
     "Jedes Spiel hat einen Puls."),
    ("v02", "overview", 1.6, "But this time... the world can feel yours.",
     "Aber diesmal... spürt die Welt deinen."),
    ("v03", "overview", L + 1.9, "HypeBlock.",
     "HypeBlock."),
    ("v04", "hud", 0.7, "Connect HypeRate once, and your real heart rate lives right in your HUD. Beat for beat.",
     "Einmal mit HypeRate verbinden, und dein echter Puls schlägt direkt in deinem HUD. Schlag für Schlag."),
    ("v05", "states", 0.5, "Place a HypeBlock. It reads your pulse, and turns it into redstone.",
     "Stell einen HypeBlock hin. Er liest deinen Puls und macht daraus Redstone."),
    ("v06", "states", 6.6, "Orange: it's counting down...",
     "Orange: der Countdown läuft..."),
    ("v07", "states", 9.6, "...bright red means power.",
     "...hellrot heißt: Strom."),
    ("v08", "heartbeat", 0.8, "Set it to Heartbeat, and redstone pulses with every beat of your heart.",
     "Im Herzschlag-Modus pulsiert dein Redstone mit jedem Schlag deines Herzens."),
    ("v09", "strength", 1.0, "Signal strength turns your BPM into power, from one to fifteen. The more hyped you get, the further it reaches.",
     "Signalstärke macht aus deinen BPM eine Stärke von eins bis fünfzehn. Je mehr Hype, desto weiter reicht das Signal."),
    ("v10", "calmdoor", 0.6, "Or flip the rule. This door only opens if you stay calm. Below eighty, for five seconds.",
     "Oder dreh die Regel um. Diese Tür öffnet sich nur, wenn du ruhig bleibst. Unter achtzig, fünf Sekunden lang."),
    ("v11", "calmdoor", D + 0.9, "Breathe... and you're in.",
     "Durchatmen... und du bist drin."),
    ("v12", "bridge", 0.4, "The HypeBridge. Over one-ten, the warning lamp goes on.",
     "Die HypeBridge. Über hundertzehn geht die Warnlampe an."),
    ("v13", "bridge", 4.8, "Hold it for five seconds...",
     "Halte das fünf Sekunden..."),
    ("v14", "bridge", B + 0.4, "...and the bridge opens. Right over the lava.",
     "...und die Brücke öffnet sich. Direkt über der Lava."),
    ("v15", "settings", 0.6, "Owner only, or the whole group. Average or highest. Threshold, delay, range. All in one screen.",
     "Nur der Besitzer oder die ganze Gruppe. Durchschnitt oder Höchstwert. Schwelle, Verzögerung, Bereich. Alles in einem Fenster."),
    ("v16", "command", 0.6, "And for map makers: every heart rate as a command result. Scoreboards, data packs, anything.",
     "Und für Map-Bauer: jeder Puls als Befehlsergebnis. Scoreboards, Datenpakete, alles."),
    ("v17", "finale", 0.6, "So... what will you build?",
     "Also... was baust du?"),
    ("v18", "finale", 3.2, "Traps.", "Fallen."),
    ("v19", "finale", 4.1, "Doors.", "Türen."),
    ("v20", "finale", 5.0, "Boss fights.", "Bosskämpfe."),
    ("v21", "finale", 6.0, "Races.", "Rennen."),
    ("v22", "finale", 8.2, "Your heart is the new redstone.",
     "Dein Herz ist das neue Redstone."),
    ("v23", "end", 1.3, "HypeBlock. Powered by HypeRate.",
     "HypeBlock. Powered by HypeRate."),
]
