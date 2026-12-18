"""
Scenerna Våg, Vatten och Lava: Polarnatts skuggare, gjorda för tv:n.

Läser siden.agsl, vatten.agsl och lava.agsl (kopior ur launchern, orörda) och
skriver SceneShaders.kt med två versioner av varje:

  - SkSL för Windows: Skia ritar den, precis som Android ritar AGSL.
  - GLSL ES 3.00 för Shield: Android 11 har ingen AGSL, så OpenGL ES ritar den.

Det som ändras för tv:n:

  - Inga tryck, ingen lutning, inget svep och ingen laddning: de blir konstanter.
  - Sidenbandets fysik (uY, uTw) står i vila, alltså noll, och räknas inte alls.
  - uView (zoom, x, y): hur stor del av scenen som syns och var. Launchern är
    gjord för en stående telefon; tv:n ligger ner och är bred.
  - Kommentarerna tas bort (somliga drivrutiner tål inte å, ä och ö i dem).

  python3 scener.py            skriver SceneShaders.kt
  python3 scener.py --check    kontrollerar att SceneShaders.kt stämmer med källorna
  python3 scener.py --ut DIR   skriver dessutom <namn>.sksl och <namn>.frag till DIR
"""
import argparse
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
KOTLIN = os.path.normpath(
    os.path.join(HERE, "..", "..", "src", "main", "kotlin", "se", "norrsken", "tv", "desktop", "ui", "SceneShaders.kt")
)

# Namnet i Kotlin och källfilen.
SCENES = [("SIDEN", "siden"), ("VATTEN", "vatten"), ("LAVA", "lava")]

# Tv:ns egna skuggare (inte ur launchern): bara kommentarerna tas bort och GLSL görs.
OWN = [("GNISTOR", "gnistor"), ("LEVANDE", "levande"), ("STADION", "stadion"), ("RIDA", "rida"), ("SYRA", "syra")]

# Det tv:n inte har: inget tryck (äldre än 2,4 s ritas inte), ingen lutning,
# inget svep, och full laddning utan laddare.
CONSTS = {
    "uTilt": "float2(0.0, 0.0)",
    "uTouch": "float3(0.0, 0.0, 99.0)",
    "uTouch2": "float3(0.0, 0.0, 99.0)",
    "uTouch3": "float3(0.0, 0.0, 99.0)",
    "uPing": "float3(0.0, 0.0, 99.0)",
    "uScroll": "0.0",
    "uCharge": "float4(1.0, 0.0, 99.0, 1.0)",
}
# Fysikens noder: i vila är de noll.
REMOVED = {"uY", "uTw"}

GLSL_HEADER = "#version 300 es\nprecision highp float;\nprecision highp int;\n\n"
GLSL_MAIN = """out vec4 fragColor;

void main() {
    // Bilden ritas uppifrån som i Skia: y nedåt, mitt i bildpunkten.
    vec2 fc = vec2(gl_FragCoord.x, uRes.y - gl_FragCoord.y);
    fragColor = clamp(mainImage(fc), 0.0, 1.0);
}
"""


def fail(name, message):
    raise SystemExit(f"{name}: {message}")


def replace_exact(src, old, new, name, count=1):
    n = src.count(old)
    if n != count:
        fail(name, f"väntade {count} av {old!r}, fann {n}")
    return src.replace(old, new)


def remove_block(src, start_pattern, name):
    """Tar bort satsen som börjar med [start_pattern] och dess { … }, hela rader."""
    m = re.search(start_pattern, src)
    if not m:
        fail(name, f"hittade inte {start_pattern}")
    i = src.index("{", m.end())
    depth = 0
    end = -1
    for j in range(i, len(src)):
        if src[j] == "{":
            depth += 1
        elif src[j] == "}":
            depth -= 1
            if depth == 0:
                end = j + 1
                break
    if end < 0:
        fail(name, "blocket tar aldrig slut")
    line_start = src.rfind("\n", 0, m.start()) + 1
    if end < len(src) and src[end] == "\n":
        end += 1
    return src[:line_start] + src[end:]


def strip_comments(src):
    text = re.sub(r"/\*.*?\*/", "", src, flags=re.S)
    lines = []
    for line in text.split("\n"):
        i = line.find("//")
        if i >= 0:
            line = line[:i]
        lines.append(line.rstrip())
    text = "\n".join(lines)
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip() + "\n"


def tv(src, name):
    """Launcherns skuggare som tv:n vill ha den (SkSL, som AGSL)."""
    src = strip_comments(src)
    out = []
    for line in src.split("\n"):
        m = re.match(r"\s*uniform\s+(\w+)\s+(\w+)\s*(\[\d+\])?\s*;", line)
        if m and m.group(2) in REMOVED:
            continue
        if m and m.group(2) in CONSTS:
            out.append(f"const {m.group(1)} {m.group(2)} = {CONSTS[m.group(2)]};")
            continue
        out.append(line)
        if m and m.group(2) == "uDim":
            # Zoom och läge: x = hur många skärmbredder av scenen som syns, y och z = förskjutning.
            out.append("uniform float4 uView;")
    src = "\n".join(out)
    if "uniform float4 uView;" not in src:
        fail(name, "ingen uDim att sätta uView efter")

    # Fysiken i vila: noderna är noll, så slingan som läser dem behövs inte.
    if "uY[" in src or "uTw[" in src:
        src = replace_exact(src, "    float nf = (p.x + 0.8) / 0.052;\n", "", name)
        src = remove_block(src, r"for \(int j = 0; j < 32; j\+\+\)", name)
        if re.search(r"\buY\b|\buTw\b", src):
            fail(name, "uY eller uTw finns kvar")

    # pow av ett negativt tal är odefinierat (NaN på somliga grafikkort, och pixeln blir
    # svart): bubblornas kant i Vatten kvadrerar ett tal som kan vara negativt.
    rim = "float rimb = exp(-pow((db - rb * 0.9) / (rb * 0.07 + px * 0.7), 2.0));"
    if rim in src:
        src = replace_exact(src, rim, "float rimx = (db - rb * 0.9) / (rb * 0.07 + px * 0.7); float rimb = exp(-rimx * rimx);", name)

    # Utan laddare står fronten (tomt glas, kall sten) långt utanför bilden.
    if "float xf = mix(0.62," in src:
        src = replace_exact(src, "float xf = mix(0.62,", "float xf = mix(9.0,", name)

    # Hur mycket som syns: på telefonen en skärmbredd, på tv:n fler.
    src = replace_exact(
        src,
        "vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W);",
        "vec2 p = vec2((fc.x - 0.5 * W) / W, (fc.y - 0.5 * H) / W) * uView.x + uView.yz;",
        name,
    )
    src = replace_exact(src, "float px = 1.0 / W;", "float px = uView.x / W;", name)
    halves = src.count("float hh = 0.5 * H / W;") + src.count("float hh = 0.5 * uRes.y / uRes.x;")
    if halves != 1:
        fail(name, f"väntade en halv höjd (hh), fann {halves}")
    src = src.replace("float hh = 0.5 * H / W;", "float hh = 0.5 * H / W * uView.x;")
    src = src.replace("float hh = 0.5 * uRes.y / uRes.x;", "float hh = 0.5 * uRes.y / uRes.x * uView.x;")

    if re.search(r"[^\x00-\x7f]", src):
        fail(name, "tecken utanför ASCII finns kvar")
    if '"""' in src or "$" in src:
        fail(name, "kan inte stå i en Kotlin-sträng")
    return src


def glsl(sksl, name):
    """Samma skuggare i GLSL ES 3.00, för OpenGL ES på Shield."""
    m = re.search(r"half4 main\(float2 fragCoord\) \{\n.*?\n\}\n?", sksl, flags=re.S)
    if not m:
        fail(name, "hittade inte main")
    body = sksl[: m.start()] + GLSL_MAIN + sksl[m.end():]
    # En bild som skuggaren läser (Skia: en barnskuggare i bildens mått; OpenGL: en textur, 0–1).
    body = re.sub(r"uniform shader (\w+);", r"uniform sampler2D \1;", body)
    body = re.sub(r"(\w+)\.eval\(([^()]*)\)", r"texture(\1, (\2) / uImgSize)", body)
    for a, b in (
        ("float2", "vec2"),
        ("float3", "vec3"),
        ("float4", "vec4"),
        ("half2", "vec2"),
        ("half3", "vec3"),
        ("half4", "vec4"),
        ("half", "float"),
    ):
        body = re.sub(r"\b%s\b" % a, b, body)
    return GLSL_HEADER + body


def own(src, name):
    """En skuggare skriven för tv:n: som den är, utan kommentarer."""
    src = strip_comments(src)
    if re.search(r"[^\x00-\x7f]", src):
        fail(name, "tecken utanför ASCII finns kvar")
    if '"""' in src or "$" in src:
        fail(name, "kan inte stå i en Kotlin-sträng")
    return src


def build():
    result = []
    for key, name in SCENES + OWN:
        with open(os.path.join(HERE, f"{name}.agsl"), encoding="utf-8") as f:
            src = f.read()
        sksl = tv(src, name) if (key, name) in SCENES else own(src, name)
        result.append((key, name, sksl, glsl(sksl, name)))
    return result


def kotlin(scenes):
    lines = [
        "package se.norrsken.tv.desktop.ui",
        "",
        "// Skapad av windows/verktyg/scener/scener.py ur Polarnatts skuggare. Ändra inte här:",
        "// ändra i scener.py (eller källorna bredvid den) och kör skriptet igen.",
        "",
        "/**",
        " * Skuggarna till de levande bakgrunderna (LiveScenes.kt): SkSL för Skia på",
        " * Windows och GLSL ES 3.00 för OpenGL ES på Shield. Samma bild i båda.",
        " */",
        "internal object SceneShaders {",
    ]
    for key, name, sksl, frag in scenes:
        lines.append(f"    /** {name}.agsl för Skia (Windows). */")
        lines.append(f'    val {key}_SKSL: String = """')
        lines.append(sksl.rstrip("\n"))
        lines.append('"""')
        lines.append("")
        lines.append(f"    /** {name}.agsl för OpenGL ES (Shield). */")
        lines.append(f'    val {key}_GLSL: String = """')
        lines.append(frag.rstrip("\n"))
        lines.append('"""')
        lines.append("")
    if lines[-1] == "":
        lines.pop()
    lines.append("}")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true", help="kontrollera att SceneShaders.kt stämmer")
    parser.add_argument("--ut", help="skriv också .sksl och .frag hit")
    args = parser.parse_args()
    scenes = build()
    text = kotlin(scenes)
    if args.ut:
        os.makedirs(args.ut, exist_ok=True)
        for _, name, sksl, frag in scenes:
            with open(os.path.join(args.ut, f"{name}.sksl"), "w", encoding="utf-8") as f:
                f.write(sksl)
            with open(os.path.join(args.ut, f"{name}.frag"), "w", encoding="utf-8") as f:
                f.write(frag)
    if args.check:
        with open(KOTLIN, encoding="utf-8") as f:
            if f.read() != text:
                print("SceneShaders.kt stämmer inte med källorna: kör scener.py.", file=sys.stderr)
                sys.exit(1)
        print("SceneShaders.kt stämmer.")
        return
    with open(KOTLIN, "w", encoding="utf-8") as f:
        f.write(text)
    print("Skrev", KOTLIN, len(text), "tecken")


if __name__ == "__main__":
    main()
