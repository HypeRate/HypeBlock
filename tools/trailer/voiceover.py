"""Records the voice-over lines with ElevenLabs (voice "Henny").

    python tools/trailer/voiceover.py [--lang en|de] [--only v03,v14] [--list]

The API key is read from elevenlabs-api-key.txt in the repo root (git-ignored), never from the code.
Voice and model can be overridden with ELEVEN_VOICE_ID / ELEVEN_MODEL; by default the voice named
"Henny" and the newest v4 model the key can use are picked. Output: build/trailer/vo/<lang>/<id>.mp3
"""
import argparse
import json
import os
import sys
import urllib.request

sys.path.insert(0, os.path.dirname(__file__))
import mc  # noqa: E402
from script import LINES, SHORT_LINES  # noqa: E402

API = "https://api.elevenlabs.io"


def key():
    path = os.path.join(mc.ROOT, "elevenlabs-api-key.txt")
    if not os.path.exists(path):
        raise SystemExit("Put the ElevenLabs API key into elevenlabs-api-key.txt in the repo root")
    return open(path).read().strip()


def call(path, body=None, raw=False):
    req = urllib.request.Request(API + path, data=json.dumps(body).encode() if body is not None else None,
                                 headers={"xi-api-key": key(), "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            data = r.read()
    except urllib.error.HTTPError as e:
        raise SystemExit(f"ElevenLabs {path.split('?')[0]}: HTTP {e.code} {e.read()[:500].decode(errors='replace')}")
    return data if raw else json.loads(data)


def find_voice():
    if os.environ.get("ELEVEN_VOICE_ID"):
        return os.environ["ELEVEN_VOICE_ID"], "env"
    voices = call("/v2/voices?search=Henny&page_size=50").get("voices", [])
    if not voices:
        raise SystemExit("No voice named Henny found for this API key")
    v = voices[0]
    return v["voice_id"], v["name"]


def find_model():
    if os.environ.get("ELEVEN_MODEL"):
        return os.environ["ELEVEN_MODEL"]
    models = call("/v1/models")
    tts = [m for m in models if m.get("can_do_text_to_speech")]
    v4 = [m for m in tts if "v4" in m["model_id"].lower() or "v4" in m.get("name", "").lower()]
    if not v4:
        raise SystemExit("No v4 model for this key. Models: " + ", ".join(m["model_id"] for m in tts))
    return v4[0]["model_id"]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--lang", default="en", choices=["en", "de"])
    ap.add_argument("--only", default="")
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--script", default="trailer", choices=["trailer", "short"])
    args = ap.parse_args()
    voice, vname = find_voice()
    model = find_model()
    print(f"voice {vname} ({voice}), model {model}")
    if args.list:
        return
    lines = SHORT_LINES if args.script == "short" else LINES
    out = os.path.join(mc.ROOT, "build/trailer/vo", args.lang if args.script == "trailer" else f"short-{args.lang}")
    os.makedirs(out, exist_ok=True)
    only = set(filter(None, args.only.split(",")))
    texts = [(i, en if args.lang == "en" else de) for i, _, _, en, de in lines]
    for n, (lid, text) in enumerate(texts):
        if only and lid not in only:
            continue
        body = {
            "text": text,
            "model_id": model,
            "previous_text": texts[n - 1][1] if n > 0 else None,
            "next_text": texts[n + 1][1] if n + 1 < len(texts) else None,
        }
        audio = call(f"/v1/text-to-speech/{voice}?output_format=mp3_44100_128", body, raw=True)
        with open(os.path.join(out, lid + ".mp3"), "wb") as fh:
            fh.write(audio)
        print(lid, len(audio), "bytes:", text)


if __name__ == "__main__":
    main()
