"""Varianten des Prüfteils: erfundene Partner, Adressen und Personen je Seed (Schalter ``--varianten``).

Alle Namen sind erfunden; nur Postleitzahlen und Orte sind echt. Dieselben Werte pro Seed und Schlüssel, damit der
Katalog innerhalb eines Laufs konsistent bleibt. Die Mandantendaten von UriNet ändern sich nie.
"""

from __future__ import annotations

import random

NACHNAMEN = [
    "Zwyssig", "Arnold", "Gisler", "Epp", "Infanger", "Lussmann", "Baumann", "Gamma", "Furger", "Tresch", "Walker",
    "Herger", "Stadler", "Muheim", "Püntener", "Schuler", "Bissig", "Aschwanden", "Bühler", "Danioth", "Gnos", "Planzer",
    "Imholz", "Regli", "Russi", "Simmen", "Tschudi", "Wipfli", "Ziegler", "Camenzind", "Dittli", "Fedier", "Gamper",
    "Hauser", "Jauch", "Kempf", "Loretz", "Marty", "Nager", "Oechslin", "Probst", "Rieder", "Sidler", "Tanner",
    "Uttinger", "Vonesch", "Zurfluh",
]
STAEMME = [
    "Reuss", "Schächen", "Gotthard", "Klausen", "Surenen", "Fels", "Föhn", "Urner", "Alp", "Berg", "Tal", "See", "Wald",
    "Sonnen", "Mond", "Lawinen", "Birken", "Linden", "Ahorn", "Tannen", "Eichen", "Buchen", "Nuss", "Kastanien", "Rosen",
    "Firn", "Gletscher", "Kristall", "Morgen", "Abend", "Nebel", "Wind", "Stein", "Quell", "Brunnen", "Matt", "Rigi",
    "Pilatus", "Titlis", "Bristen",
]
VORNAMEN = ["Heidi", "Marta", "Rosa", "Anna", "Verena", "Silvia", "Ruth", "Elsbeth", "Margrit", "Doris", "Lea", "Nora",
            "Corinne", "Sandra", "Monika", "Franziska", "Judith", "Claudia"]
FR_NAMEN = ["Morand", "Rochat", "Favre", "Girard", "Monnet", "Bovet", "Chappuis", "Jaquet", "Perret", "Rey",
            "Zufferey", "Bonvin", "Dubois", "Fournier", "Gaillard", "Maillard"]
FR_STAEMME = ["Vergers", "Alpes", "Mélèzes", "Cimes", "Lumière", "Glaciers", "Crêtes", "Sapins", "Bouleaux",
              "Pâturages", "Cerisiers", "Noyers"]
IT_STAEMME = ["Ceresio", "Verbano", "Maggia", "Ticino", "Gambarogno", "Tresa", "Brenno", "Moesa", "Blenio", "Onsernone",
              "Lavizzara", "Malcantone", "Castagni", "Sottoceneri"]
STRASSEN_ENDUNG = ["weg", "strasse", "gasse", "matt", "hof", "rain", "acker"]

ORTE = {
    "ur": [("6460", "Altdorf UR"), ("6454", "Flüelen"), ("6472", "Erstfeld"), ("6467", "Schattdorf"),
           ("6468", "Attinghausen"), ("6463", "Bürglen UR"), ("6465", "Unterschächen"), ("6484", "Wassen UR"),
           ("6475", "Bristen"), ("6474", "Amsteg"), ("6487", "Göschenen"), ("6490", "Andermatt"), ("6461", "Isenthal"),
           ("6452", "Sisikon"), ("6466", "Bauen"), ("6493", "Hospental"), ("6491", "Realp")],
    "ch": [("6003", "Luzern"), ("6300", "Zug"), ("6430", "Schwyz"), ("6440", "Brunnen"), ("8400", "Winterthur"),
           ("3011", "Bern"), ("6010", "Kriens"), ("6370", "Stans"), ("8001", "Zürich"), ("9000", "St. Gallen"),
           ("4001", "Basel"), ("5000", "Aarau"), ("7000", "Chur"), ("3600", "Thun"), ("6210", "Sursee"),
           ("6280", "Hochdorf"), ("8200", "Schaffhausen"), ("6340", "Baar"), ("6048", "Horw")],
    "fr": [("1950", "Sion"), ("1700", "Fribourg"), ("1000", "Lausanne"), ("1200", "Genève"), ("2000", "Neuchâtel"),
           ("1800", "Vevey"), ("1920", "Martigny"), ("1870", "Monthey")],
    "it": [("6500", "Bellinzona"), ("6900", "Lugano"), ("6600", "Locarno"), ("6780", "Airolo"), ("6710", "Biasca"),
           ("6830", "Chiasso"), ("6850", "Mendrisio"), ("6760", "Faido")],
}
_AUSLAND = {"pixelkiste", "bergnetz", "wolkenwerk", "talwind", "papeterie", "imhof", "foehnwind", "mythenstein",
            "hagelwolke"}
_FR = {"alpwerk", "dubey"}
_IT = {"calcolo", "leventina"}

VORLAGEN = {
    "dorfladen": ["Dorfladen {n}", "Lebensmittel {n}", "Quartierladen {n}"],
    "tankstelle": ["Tankstelle {s}brugg", "Tankstelle {n}", "Autohof {s}matt"],
    "gasthaus": ["Gasthaus {s}hof", "Gasthaus zum {s}", "Berggasthaus {s}matt", "Restaurant {n}"],
    "parking": ["Parking {s}matt", "Parkhaus {n}", "Parking {s}platz"],
    "oev": ["Verkehrsverbund {s}see", "Busbetrieb {r}", "Bahnen {r}"],
    "paket": ["PaketPunkt {r}", "Postagentur {s}dorf", "Paketstation {n}"],
    "baumarkt": ["Bau- und Hobbymarkt {r}", "Baumarkt {n}", "Heimwerkerzentrum {r}"],
    "kiosk": ["Kiosk am {s}platz", "Kiosk {n}", "Kiosk {s}eck"],
    "pixelkiste": ["{s}kiste Versand GmbH", "{s}box Versand GmbH", "{n} Online-Shop GmbH"],
    "bergnetz": ["{s}netz Hosting AG", "{s}cloud Hosting AG", "{n} Webhosting AG"],
    "wolkenwerk": ["{s}werk Software AG", "{s}code Software AG", "{n} Software AG"],
    "talwind": ["{s}wind Telecom AG", "{s}funk Telecom AG", "{n} Telecom AG"],
    "druckerei": ["Druckerei {n} & {m} AG", "Druckerei {s}hof AG", "{n} Druck AG"],
    "papeterie": ["Papeterie {n} AG", "Papeterie {s}blick AG", "Bürobedarf {n} AG"],
    "calcolo": ["Calcolo {i} SA", "Informatica {i} SA", "{i} Computer SA"],
    "alpwerk": ["{fs} Photographie Sàrl", "Studio {fn} Sàrl", "{fs} Images Sàrl"],
    "kabelwerk": ["{s}werk Montagen GmbH", "Elektromontagen {n} GmbH", "{n} Installationen GmbH"],
    "zurfluh": ["Holzbau {n} GmbH", "Zimmerei {n} GmbH", "Schreinerei {n} & Söhne"],
    "mattli": ["Physiotherapie {n}", "Praxis {n} Physiotherapie", "Massagepraxis {n}"],
    "musikfreunde": ["Verein Musikfreunde {o}", "Musikgesellschaft {o}", "Männerchor {o}"],
    "tresch": ["Bäckerei-Café {n}", "Café-Bäckerei {n}", "Konditorei {n}"],
    "planzer": ["Gärtnerei {n}", "Blumen {n}", "Gartenbau {n}"],
    "treuhand": ["Treuhand {n} & Partner AG", "Treuhandbüro {n} AG", "{n} & {m} Treuhand AG"],
    "herger": ["Schreinerei {n} AG", "Möbel {n} AG", "Innenausbau {n} AG"],
    "gitschenblick": ["Hotel {s}blick", "Hotel {s}hof", "Berghotel {s}"],
    "dubey": ["Atelier Céramique {fn}", "Atelier {fn} Poterie", "Céramique {fn} Sàrl"],
    "muheim": ["Velo {n} GmbH", "Bike {n} GmbH", "Zweirad {n} GmbH"],
    "imholz": ["Garage {n} AG", "Auto {n} AG", "Autowerkstatt {n} AG"],
    "ausgleichskasse": ["Ausgleichskasse {r}", "AHV-Zweigstelle {r}", "Sozialversicherungen {r}"],
    "steuer": ["Steuerverwaltung {r}", "Steueramt {r}", "Kantonales Steueramt {r}"],
    "foehnwind": ["{s}wind Versicherungen AG", "{s}schutz Versicherungen AG", "{n} Versicherungen AG"],
    "mythenstein": ["{s}stein Taggeld AG", "{s}fels Krankentaggeld AG", "{n} Taggeld AG"],
    "hagelwolke": ["{s}wolke Assekuranz AG", "{s}schirm Assekuranz AG", "{n} Assekuranz AG"],
    "handelsregister": ["Handelsregisteramt {r}", "Handelsregister {r}", "Amt für Handelsregister {r}"],
    "leventina": ["Cassa di compensazione {i}", "Cassa AVS {i}", "Cassa di compensazione cantonale {i}"],
    "backstube": ["Backstube {n}", "Bäckerei {s}hof", "Backstube am {s}"],
    "drogerie": ["Drogerie {s}kraut", "Drogerie {n}", "Apotheke und Drogerie {n}"],
    "tankhof": ["Tankhof {o}", "Tankstelle {s}hof", "Tankhof {n}"],
    "seestern": ["Kaffee & Kiosk {s}", "Café-Kiosk {n}", "Kaffee & Kiosk am {s}platz"],
    "baumann": ["Elektro {n} & {m} GmbH", "Elektro {n} GmbH", "{n} Elektroinstallationen GmbH"],
    "putzwerk": ["Putzwerk {s} GmbH", "Reinigung {n} GmbH", "Sauber {s} GmbH"],
    "hafenmole": ["Parking {s}mole", "Parkplatz {s}hafen", "Parking am {s}"],
    "imhof": ["{v} {n}"],
}


def _gruppe(schluessel: str) -> str:
    if schluessel in _FR:
        return "fr"
    if schluessel in _IT:
        return "it"
    return "ch" if schluessel in _AUSLAND else "ur"


def _strasse(r: random.Random, gruppe: str) -> str:
    if gruppe == "fr":
        return r.choice([f"Chemin des {r.choice(FR_STAEMME)}", f"Rue de {r.choice(FR_NAMEN)}",
                         f"Avenue du {r.choice(FR_STAEMME)}"])
    if gruppe == "it":
        return r.choice([f"Via {r.choice(IT_STAEMME)}", f"Viale {r.choice(IT_STAEMME)}"])
    return r.choice(STAEMME) + r.choice(STRASSEN_ENDUNG)


def firma(seed: int, schluessel: str) -> tuple[str, str, str, str, str]:
    """Name, Strasse, Hausnummer, PLZ und Ort einer erfundenen Firma; je Seed und Schlüssel fest."""
    r = random.Random(f"golden-{seed}-name-{schluessel}")
    gruppe = _gruppe(schluessel)
    plz, ort = r.choice(ORTE[gruppe])
    nachnamen = r.sample(NACHNAMEN, 2)
    name = r.choice(VORLAGEN[schluessel]).format(
        n=nachnamen[0], m=nachnamen[1], s=r.choice(STAEMME), r=r.choice(STAEMME) + "tal",
        i=r.choice(IT_STAEMME), fs=r.choice(FR_STAEMME), fn=r.choice(FR_NAMEN), o=ort.removesuffix(" UR"),
        v=r.choice(VORNAMEN))
    return name, _strasse(r, gruppe), str(r.randint(1, 60)), plz, ort


def person(seed: int) -> tuple[str, str, str]:
    """Vorname, Nachname und Ort der Person auf der Handquittung."""
    r = random.Random(f"golden-{seed}-person")
    return r.choice(VORNAMEN), r.choice(NACHNAMEN), r.choice(ORTE["ur"])[1].removesuffix(" UR")
