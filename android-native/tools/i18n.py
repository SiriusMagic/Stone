#!/usr/bin/env python3
"""Traducciones de Stone, y de cualquier app de la familia (solo biblioteca estándar de Python).

Español en res/values/*strings.xml es la fuente (strings.xml y cualquier otro archivo cuyo nombre acabe en
strings.xml). Cada idioma vive en res/values-xx/ con los mismos nombres de archivo.

    python3 tools/i18n.py check                    # todo completo, marcadores %1$s iguales, plurales correctos,
                                                   # lista de StoneLanguages = carpetas = locales_config.xml
    python3 tools/i18n.py locales                  # rehace res/xml/locales_config.xml desde las carpetas
    python3 tools/i18n.py importar DIR             # DIR/<código>.txt («clave<TAB>texto»; plurales «clave#one»)
                                                   # -> res/values-xx/strings.xml
    python3 tools/i18n.py memoria SALIDA.tsv       # memoria de traducción: texto en español -> cada idioma
    python3 tools/i18n.py rellenar RES MEMORIA.tsv # otra app: crea/completa RES/values-xx/strings.xml con
                                                   # las frases que tienen el mismo texto en español

Opciones: --res RUTA (por defecto app/src/main/res de Stone), --idiomas RUTA.kt (lista con "código" to "Nombre").
Reusar en otra app: copia este archivo, ejecuta «memoria» aquí y «rellenar» allí; solo quedan por traducir las
frases propias de esa app (check las lista).
"""
import argparse, csv, os, re, sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_RES = os.path.join(ROOT, "app/src/main/res")
DEFAULT_LIST = os.path.join(ROOT, "app/src/main/java/com/zirakusa/stone/nativeapp/data/persistence/StoneLanguages.kt")

# Plural forms Android asks for, besides "other" (CLDR cardinal rules).
PLURALS = {
    "es": "one many", "en": "one", "af": "one", "az": "one", "in": "", "ms": "", "ca": "one many", "da": "one",
    "de": "one", "et": "one", "tl": "one", "fr": "one many", "hr": "one few", "zu": "one", "it": "one many",
    "sw": "one", "lv": "zero one", "lt": "one few many", "hu": "one", "nl": "one", "uz": "one",
    "pl": "one few many", "pt": "one many", "ro": "one few", "sk": "one few many", "sl": "one two few",
    "fi": "one", "sv": "one", "vi": "", "tk": "one", "tr": "one", "cs": "one few many", "el": "one", "bg": "one",
    "ru": "one few many", "sr": "one few", "tg": "one", "uk": "one few many", "iw": "one two", "ur": "one",
    "ar": "zero one two few many", "fa": "one", "pa-Arab": "one", "mr": "one", "hi": "one", "bn": "one",
    "pa": "one", "gu": "one", "ta": "one", "te": "one", "kn": "one", "ml": "one", "th": "", "lo": "", "my": "",
    "ka": "one", "am": "one", "km": "", "zh": "", "ja": "", "ko": "",
}
ORDER = ["zero", "one", "two", "few", "many", "other"]
RTL = {"iw", "ur", "ar", "fa", "pa-Arab"}
# Same text in every language (names, symbols): filled in when a translation leaves them out.
SAME_EVERYWHERE = {"app_name", "stone", "video_details", "diagnostics_android", "custom_hex", "eq_rnb", "copyright_stone"}
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[sdf]|%%")


def folder(code: str) -> str:
    if code == "es":
        return "values"
    if "-" in code:  # pa-Arab -> values-b+pa+Arab
        return "values-b+" + code.replace("-", "+")
    return "values-" + code


def code_of(folder_name: str) -> str:
    rest = folder_name[len("values-"):]
    return rest[2:].replace("+", "-") if rest.startswith("b+") else rest


def plural_forms(code: str):
    return PLURALS.get(code, "one").split() + ["other"]


def load(path: str):
    """{key: text} and {key: {quantity: text}} plus the formatted="false" keys, in file order."""
    strings, plurals, unformatted, order = {}, {}, set(), []
    if not os.path.exists(path):
        return strings, plurals, unformatted, order
    for e in ET.parse(path).getroot():
        name = e.get("name")
        if e.tag == "string":
            strings[name] = unescape("".join(e.itertext()))
        elif e.tag == "plurals":
            plurals[name] = {i.get("quantity"): unescape("".join(i.itertext())) for i in e}
        else:
            continue
        if e.get("formatted") == "false":
            unformatted.add(name)
        order.append((e.tag, name))
    return strings, plurals, unformatted, order


def unescape(text: str) -> str:
    text = text.strip()
    if len(text) >= 2 and text[0] == text[-1] == '"':
        text = text[1:-1]
    return re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m.group(1), m.group(1)), text)


def escape(text: str) -> str:
    text = text.replace("\\", "\\\\").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    text = text.replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n").replace("\t", "\\t")
    if text[:1] in ("@", "?"):
        text = "\\" + text
    return text


def placeholders(text: str):
    return sorted(PLACEHOLDER.findall(text))


def source_files(res: str):
    """Spanish source files: strings.xml first, then every other values/*strings.xml."""
    names = [n for n in os.listdir(os.path.join(res, "values")) if n.endswith("strings.xml")]
    return sorted(names, key=lambda n: (n != "strings.xml", n))


def load_all(res: str, code: str):
    """Every source file of one language, merged: like load(), plus {key: file name}."""
    strings, plurals, unformatted, order, where = {}, {}, set(), [], {}
    for name in source_files(res):
        s, p, u, o = load(os.path.join(res, folder(code), name))
        strings.update(s); plurals.update(p); unformatted |= u; order += o
        where.update({k: name for _, k in o})
    return strings, plurals, unformatted, order, where


def write(res: str, code: str, strings: dict, plurals: dict):
    _, _, unformatted, order, where = load_all(res, "es")
    files = {}
    for tag, name in order:
        attr = ' formatted="false"' if name in unformatted else ""
        lines = files.setdefault(where[name], [])
        if tag == "string":
            if name in strings:
                lines.append(f'    <string name="{name}"{attr}>{escape(strings[name])}</string>')
        elif name in plurals:
            items = "".join(f'<item quantity="{q}">{escape(plurals[name][q])}</item>'
                            for q in plural_forms(code) if q in plurals[name])
            lines.append(f'    <plurals name="{name}"{attr}>{items}</plurals>')
    os.makedirs(os.path.join(res, folder(code)), exist_ok=True)
    for file_name, lines in files.items():
        if not lines:
            continue
        with open(os.path.join(res, folder(code), file_name), "w", encoding="utf-8") as f:
            f.write("\n".join(['<?xml version="1.0" encoding="utf-8"?>', "<resources>"] + lines + ["</resources>"]) + "\n")


def listed_codes(path: str):
    if not os.path.exists(path):
        return None
    return re.findall(r'"([a-zA-Z]{2,3}(?:-[A-Za-z]{4})?)" to "', open(path, encoding="utf-8").read())


def res_codes(res: str):
    found = []
    for name in sorted(os.listdir(res)):
        if name.startswith("values-") and os.path.exists(os.path.join(res, name, "strings.xml")):
            code = code_of(name)
            if re.fullmatch(r"[a-z]{2,3}(-[A-Z][a-z]{3})?", code):
                found.append(code)
    return found


def cmd_locales(res: str, codes):
    tags = ["es"] + [{"iw": "he", "in": "id", "tl": "fil"}.get(c, c) for c in codes if c != "es"]
    os.makedirs(os.path.join(res, "xml"), exist_ok=True)
    body = "\n".join(f'    <locale android:name="{t}" />' for t in tags)
    with open(os.path.join(res, "xml", "locales_config.xml"), "w", encoding="utf-8") as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<!-- Generado por tools/i18n.py locales: los idiomas que '
                'Android ofrece en Ajustes › Apps › Idioma (Android 13+). -->\n'
                f'<locale-config xmlns:android="http://schemas.android.com/apk/res/android">\n{body}\n</locale-config>\n')
    print(f"locales_config.xml: {len(tags)} idiomas")


def cmd_check(res: str, list_path: str) -> int:
    src_strings, src_plurals, unformatted, _, _ = load_all(res, "es")
    problems = 0
    codes = res_codes(res)
    for code in codes:
        strings, plurals, _, _, _ = load_all(res, code)
        missing = [k for k in src_strings if k not in strings] + [k for k in src_plurals if k not in plurals]
        extra = [k for k in strings if k not in src_strings] + [k for k in plurals if k not in src_plurals]
        bad = []
        for k, v in strings.items():
            if k in src_strings and k not in unformatted and placeholders(v) != placeholders(src_strings[k]):
                bad.append(k)
        wrong_plurals = []
        for k, forms in plurals.items():
            if k not in src_plurals:
                continue
            if sorted(forms) != sorted(plural_forms(code)):
                wrong_plurals.append(k)
            # "other" keeps every placeholder; a form for one exact number ("one", "two", "zero") may spell it out.
            want = placeholders(src_plurals[k]["other"])
            if placeholders(forms.get("other", "")) != want or any(
                    not set(placeholders(t)) <= set(want) for t in forms.values()):
                bad.append(k)
        for label, keys in (("faltan", missing), ("sobran", extra), ("marcadores distintos", bad),
                            ("formas de plural distintas a " + " ".join(plural_forms(code)), wrong_plurals)):
            if keys:
                problems += 1
                print(f"{folder(code)}: {label}: {', '.join(keys[:12])}{' …' if len(keys) > 12 else ''} ({len(keys)})")
    listed = listed_codes(list_path)
    if listed is not None:
        if sorted(set(listed) - {"es"}) != sorted(codes):
            problems += 1
            print("La lista de idiomas y las carpetas res/values-xx no coinciden:",
                  "sin carpeta:", sorted(set(listed) - set(codes) - {"es"}), "sin lista:", sorted(set(codes) - set(listed)))
    config = os.path.join(res, "xml", "locales_config.xml")
    if os.path.exists(config):
        tags = re.findall(r'android:name="([^"]+)"', open(config, encoding="utf-8").read())
        want = ["es"] + [{"iw": "he", "in": "id", "tl": "fil"}.get(c, c) for c in (listed or codes) if c != "es"]
        if sorted(tags) != sorted(want):
            problems += 1
            print("locales_config.xml no coincide con los idiomas: ejecuta «tools/i18n.py locales»")
    print(f"{len(codes) + 1} idiomas, {len(src_strings)} textos y {len(src_plurals)} plurales: "
          + ("todo bien" if not problems else f"{problems} problemas"))
    return 1 if problems else 0


def cmd_importar(res: str, directory: str):
    src_strings, src_plurals, _, _, _ = load_all(res, "es")
    for name in sorted(os.listdir(directory)):
        if not name.endswith(".txt"):
            continue
        code = name[:-4]
        strings, plurals = {}, {}
        for line in open(os.path.join(directory, name), encoding="utf-8"):
            line = line.rstrip("\n")
            if not line.strip() or line.startswith("#") or "\t" not in line:
                continue
            key, text = line.split("\t", 1)
            text = text.replace("\\n", "\n")
            if "#" in key:
                key, quantity = key.split("#", 1)
                plurals.setdefault(key, {})[quantity] = text
            else:
                strings[key] = text
        for key in SAME_EVERYWHERE:
            if key in src_strings and key not in strings:
                strings[key] = src_strings[key]
        for key, forms in plurals.items():  # a form the language needs but the file left out: use "other"
            for q in plural_forms(code):
                forms.setdefault(q, forms.get("other", next(iter(forms.values()))))
        write(res, code, strings, plurals)
        print(f"{folder(code)}: {len(strings)} textos, {len(plurals)} plurales")


def cmd_memoria(res: str, out: str):
    src_strings, src_plurals, _, _, _ = load_all(res, "es")
    codes = res_codes(res)
    langs = {c: load_all(res, c) for c in codes}
    with open(out, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t")
        w.writerow(["es"] + codes)
        for key, text in src_strings.items():
            w.writerow([text] + [langs[c][0].get(key, "") for c in codes])
        for key, forms in src_plurals.items():  # plural rows: the Spanish "other" form, then each language as JSON-ish
            w.writerow(["#plural " + forms.get("other", "")] +
                       [" | ".join(f"{q}={t}" for q, t in langs[c][1].get(key, {}).items()) for c in codes])
    print(f"memoria: {len(src_strings) + len(src_plurals)} frases × {len(codes)} idiomas -> {out}")


def cmd_rellenar(res: str, memory: str):
    rows = list(csv.reader(open(memory, encoding="utf-8"), delimiter="\t"))
    header, rows = rows[0], rows[1:]
    table = {r[0]: r for r in rows}
    src_strings, src_plurals, _, _, _ = load_all(res, "es")
    for i, code in enumerate(header[1:], start=1):
        strings, plurals, _, _, _ = load_all(res, code)
        added = 0
        for key, text in src_strings.items():
            if key not in strings and text in table and table[text][i]:
                strings[key] = table[text][i]; added += 1
        for key, forms in src_plurals.items():
            row = table.get("#plural " + forms.get("other", ""))
            if key not in plurals and row and row[i]:
                plurals[key] = dict(p.split("=", 1) for p in row[i].split(" | ")); added += 1
        if strings or plurals:
            write(res, code, strings, plurals)
        left = len(src_strings) + len(src_plurals) - len(strings) - len(plurals)
        print(f"{folder(code)}: +{added} de la memoria, {left} por traducir")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("orden", choices=["check", "locales", "importar", "memoria", "rellenar"])
    p.add_argument("args", nargs="*")
    p.add_argument("--res", default=DEFAULT_RES)
    p.add_argument("--idiomas", default=DEFAULT_LIST)
    a = p.parse_args()
    if a.orden == "check":
        sys.exit(cmd_check(a.res, a.idiomas))
    if a.orden == "locales":
        codes = listed_codes(a.idiomas) or ["es"] + res_codes(a.res)
        cmd_locales(a.res, codes)
    elif a.orden == "importar":
        cmd_importar(a.res, a.args[0])
    elif a.orden == "memoria":
        cmd_memoria(a.res, a.args[0])
    elif a.orden == "rellenar":
        cmd_rellenar(a.args[0], a.args[1])


if __name__ == "__main__":
    main()
