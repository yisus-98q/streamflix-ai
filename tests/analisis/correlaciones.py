"""Patrones y correlaciones del comportamiento de los usuarios (datos FICTICIOS de datasets/).

Solo biblioteca estandar. Uso:  python tests/analisis/correlaciones.py  > imprime una seccion Markdown.
"""
import csv
import statistics as st
import sys
from collections import defaultdict
from pathlib import Path

DATA = Path(__file__).resolve().parents[2] / "datasets"


def read(name):
    with open(DATA / name, encoding="utf-8") as f:
        return list(csv.DictReader((l for l in f if not l.startswith("#")), delimiter=";"))


def strength(r):
    a = abs(r)
    return "muy débil" if a < 0.1 else "débil" if a < 0.3 else "moderada" if a < 0.5 else "fuerte"


def main():
    users = {u["id"]: u for u in read("users.csv")}
    titles = {t["id"]: t for t in read("titles.csv")}
    inter = read("interactions.csv")
    assert inter and users and titles, "datasets vacios"

    pairs = defaultdict(lambda: ([], []))

    def add(key, x, y):
        pairs[key][0].append(float(x)); pairs[key][1].append(float(y))

    for i in inter:
        u, t = users[i["user_id"]], titles[i["title_id"]]
        pct, rew, fav = int(i["percent_completed"]), int(i["rewatches"]), i["favorite"] == "true"
        if i["rating"]:
            add(("Calificación del usuario", "% visto"), i["rating"], pct)
            add(("Calificación del usuario", "Nota media del título"), i["rating"], t["rating"])
            add(("Calificación del usuario", "Repeticiones"), i["rating"], rew)
        add(("Duración del título (min)", "% visto"), t["duration_min"], pct)
        add(("Edad del usuario", "Año de estreno del título"), u["age"], t["year"])
        add(("Favorito (sí=1)", "% visto"), int(fav), pct)
        add(("Nota media del título", "% visto"), t["rating"], pct)
        genres = set(u["favorite_genres"].split("|"))
        add(("Título de su género favorito (sí=1)", "% visto"), int(t["genres"].split("|")[0] in genres), pct)

    print("## Patrones y correlaciones del comportamiento\n")
    print(f"Calculado con `tests/analisis/correlaciones.py` sobre {len(inter)} interacciones FICTICIAS de "
          f"{len(users)} usuarios y {len(titles)} títulos. Coeficiente de Pearson (r): de -1 a 1; "
          "0 = sin relación lineal. Correlación no implica causalidad.\n")
    print("| Variable A | Variable B | n | r de Pearson | Relación |")
    print("|---|---|---:|---:|---|")
    for (a, b), (x, y) in sorted(pairs.items(), key=lambda kv: -abs(st.correlation(*kv[1]))):
        r = st.correlation(x, y)
        print(f"| {a} | {b} | {len(x)} | {r:+.2f} | {strength(r)} {'positiva' if r > 0 else 'negativa'} |")

    # patrones por segmento: % visto medio y calificacion media
    def seg(label, key):
        agg = defaultdict(lambda: ([], []))
        for i in inter:
            k = key(users[i["user_id"]], titles[i["title_id"]])
            agg[k][0].append(int(i["percent_completed"]))
            if i["rating"]: agg[k][1].append(int(i["rating"]))
        print(f"\n**{label}**\n\n| Segmento | Interacciones | % visto medio | Calificación media |\n|---|---:|---:|---:|")
        for k in sorted(agg):
            p, r = agg[k]
            print(f"| {k} | {len(p)} | {st.mean(p):.1f} | {st.mean(r):.2f} |" if r else f"| {k} | {len(p)} | {st.mean(p):.1f} | - |")

    def age_band(u, _):
        a = int(u["age"]); return "18-24" if a < 25 else "25-34" if a < 35 else "35-49" if a < 50 else "50+"
    seg("Por edad del usuario", age_band)
    seg("Por duración preferida del usuario vs. tipo de título",
        lambda u, t: f"{u['preferred_duration']} · {t['type']}")
    seg("Por género principal del título", lambda _, t: t["genres"].split("|")[0])


if __name__ == "__main__":
    sys.exit(main())
