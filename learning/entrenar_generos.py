"""PCI fase 5 - aprendizaje hibrido: entrena en Python un clasificador de genero para frases del usuario.

Las reglas y el lexico de Java siguen mandando; este modelo solo actua cuando ellas no reconocen ningun genero
(p. ej. "algo con una casa embrujada"). Aprende el vocabulario de cada genero a partir de:
  - las palabras clave y subgeneros de los 120 titulos del catalogo (datasets/titles.csv), y
  - las frases etiquetadas del corpus de ajuste (corpus-intenciones.tsv).
Exporta una regresion logistica (pesos por palabra y genero) a TSV, que Java aplica sin necesitar Python.

Uso:  python learning/entrenar_generos.py        (requiere scikit-learn, ya instalado)
"""
import csv
import re
import sys
import unicodedata
from datetime import date
from pathlib import Path

from sklearn.feature_extraction.text import CountVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.model_selection import KFold

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "recommendation-engine/src/main/resources/pci"
TEST = ROOT / "recommendation-engine/src/test/resources/pci"
OUT = RES / "modelo-generos.tsv"

# Probabilidad minima para aceptar la prediccion (12 generos: el azar es 0,083). Un primer intento con 0,40 rechazaba
# casi todo (5/35 en frases nuevas): la probabilidad maxima mediana en validacion cruzada es 0,33. Se eligio 0,20 con
# la validacion cruzada del ENTRENAMIENTO (misma precision, cubre el 84 %), no con las frases de evaluacion.
THRESHOLD = 0.20

# Palabras sin informacion de genero o que ya usan otras reglas (formato, duracion, epoca). Debe coincidir con Java.
STOP = set("""a al algo algun alguna como con cosa cual cualquier da dame de del el en es esa ese esta este hoy
la las lo los me mi mis muy noche o otra otro pa para pasa pasame pelicula peli pon por que quiero recomienda
recomiendame se sea serie si sin sobre su sus te tengas tenga un una uno unos unas ver y ya historia rapido rapida
corta corto larga largo nueva nuevo reciente clasica antigua dure poco tiempo""".split())


def tokens(text):
    """Normaliza (minusculas, sin tildes), quita palabras vacias y aplica un stemming minimo. Igual que en Java."""
    s = unicodedata.normalize("NFD", text.lower())
    s = "".join(c for c in s if unicodedata.category(c) != "Mn")
    out = []
    for w in re.split(r"[^a-z0-9]+", s):
        if len(w) < 3 or w in STOP:
            continue
        if w.endswith("ones"):
            w = w[:-2]          # maldiciones -> maldicion
        elif w.endswith("s") and len(w) > 3:
            w = w[:-1]          # reinos -> reino
        out.append(w)
    return out


def read_tsv(path, cols):
    rows = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.strip() and not line.startswith("#"):
                rows.append(line.rstrip("\n").split("\t")[:cols])
    return rows


def samples():
    """(texto, generos validos): un titulo puede tener varios generos y acertar cualquiera de ellos es correcto."""
    out = []
    with open(ROOT / "datasets/titles.csv", encoding="utf-8") as f:
        for t in csv.DictReader((l for l in f if not l.startswith("#")), delimiter=";"):
            out.append((" ".join(t["keywords"].split("|") + [t["subgenre"]]), t["genres"].split("|")))
    for phrase, _intent, genre, *_ in read_tsv(TEST / "corpus-intenciones.tsv", 5):
        if genre != "-":
            out.append((phrase, [genre]))
    return out


def expand(rows):
    """Un ejemplo de entrenamiento por cada genero del texto."""
    return [t for t, gs in rows for _ in gs], [g for _, gs in rows for g in gs]


def fit(rows, C):
    texts, labels = expand(rows)
    vec = CountVectorizer(analyzer=tokens, binary=True)
    return vec, LogisticRegression(C=C, max_iter=2000).fit(vec.fit_transform(texts), labels)


def predict(vec, model, phrase):
    """Genero predicho o '-' si la frase no tiene palabras conocidas o la probabilidad no llega al umbral."""
    if not any(w in vec.vocabulary_ for w in tokens(phrase)):
        return "-", 0.0
    p = model.predict_proba(vec.transform([phrase]))[0]
    return (model.classes_[p.argmax()] if p.max() >= THRESHOLD else "-"), p.max()


def cross_validate(rows, C, folds=5):
    """Acierto = el genero predicho es uno de los del texto. Cobertura = se atreve a predecir (prob >= umbral)."""
    hits = covered = 0
    for train_idx, test_idx in KFold(folds, shuffle=True, random_state=42).split(rows):
        vec, model = fit([rows[i] for i in train_idx], C)
        for i in test_idx:
            g, _ = predict(vec, model, rows[i][0])
            covered += g != "-"
            hits += g in rows[i][1]
    return hits / len(rows), covered / len(rows)


def main():
    rows = samples()
    scores = {C: cross_validate(rows, C) for C in (0.3, 1, 3, 10)}
    best_c = max(scores, key=lambda c: scores[c][0])
    cv_acc = scores[best_c][0]
    vec, model = fit(rows, best_c)
    print(f"Entrenamiento: {len(rows)} textos, {len(vec.vocabulary_)} palabras, {len(model.classes_)} géneros")
    print("Validación cruzada (5 particiones): " + ", ".join(
        f"C={c}: acierta {a:.0%}, se atreve {cov:.0%}" for c, (a, cov) in scores.items()))
    print(f"Mejor C = {best_c}: acierta uno de los géneros en el {cv_acc:.0%} de los textos no vistos")

    # evaluacion en frases nunca vistas (escritas antes de entrenar)
    held = read_tsv(TEST / "corpus-aprendizaje.tsv", 2)
    ok = 0
    for phrase, expected in held:
        g, p = predict(vec, model, phrase)
        ok += g == expected
        if g != expected:
            print(f"  FALLA «{phrase}» -> {g} ({p:.2f}), esperado {expected}")
    print(f"Modelo solo, frases nuevas: {ok}/{len(held)} ({ok / len(held):.0%})")

    names = vec.get_feature_names_out()
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write(f"# Modelo aprendido de generos (PCI fase 5). Generado por learning/entrenar_generos.py el {date.today()}.\n")
        f.write(f"# Regresion logistica: {len(rows)} textos, validacion cruzada {cv_acc:.3f}, C={best_c}.\n")
        f.write("# No editar a mano: volver a entrenar.\n")
        f.write(f"@umbral\t{THRESHOLD}\n")
        f.write("@stop\t" + " ".join(sorted(STOP)) + "\n")
        f.write("@generos\t" + "\t".join(model.classes_) + "\n")
        f.write("@sesgo\t" + "\t".join(f"{b:.4f}" for b in model.intercept_) + "\n")
        for j, w in enumerate(names):
            f.write(w + "\t" + "\t".join(f"{c:.4f}" for c in model.coef_[:, j]) + "\n")
    print(f"Modelo exportado: {OUT.relative_to(ROOT)} ({len(names)} palabras)")
    assert cv_acc > 0.3, "el modelo no aprende: revisar los datos"


if __name__ == "__main__":
    sys.exit(main())
