"""
Gera os papéis de parede tipográficos da Lume (frases e nomes em hebraico) com texto perfeito.
Cada um é desenhado em HTML/CSS e fotografado pelo Chrome em modo invisível (headless), em 1440x3120.

Uso:  python tools/wallpapers/make.py            (gera todos)
      python tools/wallpapers/make.py jeova_jire  (gera só um)
Depois:  python tools/wallpapers/index.py         (miniaturas + wallpapers/index.json)
"""
import html, json, os, subprocess, sys, tempfile, pathlib

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "wallpapers" / "img"
CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
W, H = 720, 1560  # x2 = 1440x3120

FONTS = ("https://fonts.googleapis.com/css2?family=Frank+Ruhl+Libre:wght@300;500;700&family=Cormorant+Garamond:ital,wght@0,400;0,600;1,400;1,500"
         "&family=Playfair+Display:ital,wght@0,500;0,700;1,500&family=Great+Vibes&family=Archivo+Black&family=Inter:wght@300;500;800;900"
         "&family=David+Libre:wght@500&family=Noto+Serif+Hebrew:wght@300;600&display=block")

BASE_CSS = """
*{margin:0;padding:0;box-sizing:border-box}
html,body{width:720px;height:1560px;overflow:hidden}
body{position:relative;font-family:'Cormorant Garamond',serif;color:#fff;-webkit-font-smoothing:antialiased}
.abs{position:absolute;inset:0}
.center{position:absolute;left:0;right:0;text-align:center}
.grain{position:absolute;inset:0;opacity:.07;mix-blend-mode:overlay;
 background-image:url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='200' height='200'%3E%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='.9' numOctaves='3' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='100%25' height='100%25' filter='url(%23n)'/%3E%3C/svg%3E")}
.he{font-family:'Frank Ruhl Libre','Noto Serif Hebrew',serif;direction:rtl;unicode-bidi:isolate}
.gold{background:linear-gradient(180deg,#FFE9B0 0%,#F5C35B 45%,#C98A2B 100%);-webkit-background-clip:text;background-clip:text;color:transparent}
.cap{font-family:'Inter',sans-serif;font-weight:500;letter-spacing:.42em;text-transform:uppercase}
.ref{font-family:'Inter',sans-serif;font-weight:300;letter-spacing:.18em;text-transform:uppercase;opacity:.7}
"""

def esc(s): return html.escape(s)

# ---------------------------------------------------------------- estilos

def hebrew_name(w):
    """Nome de Deus em hebraico, transliteração e significado."""
    bg = w.get("bg", "radial-gradient(120% 70% at 50% 38%,#2a2140 0%,#0d0b16 60%,#050409 100%)")
    glow = w.get("glow", "rgba(255,196,92,.22)")
    return f"""
<div class=abs style="background:{bg}"></div>
<div class=abs style="background:radial-gradient(40% 22% at 50% 60%,{glow},transparent 70%)"></div>
<div class=center style="top:820px">
  <div class="he gold fit" style="font-size:{w.get('size',150)}px;font-weight:500;line-height:1.2;white-space:nowrap;display:inline-block">{esc(w['he'])}</div>
  <div style="width:56px;height:1px;background:rgba(255,220,150,.6);margin:34px auto 30px"></div>
  <div class=cap style="font-size:19px;color:#FBE3AE">{esc(w['translit'])}</div>
  <div style="font-size:40px;font-style:italic;margin-top:22px;color:rgba(255,255,255,.92)">{esc(w['meaning'])}</div>
  <div class=ref style="font-size:13px;margin-top:22px">{esc(w.get('ref',''))}</div>
</div>
<div class=grain></div>"""

def cross_phrase(w):
    """Cruz fina luminosa e uma frase."""
    bg = w.get("bg", "linear-gradient(180deg,#0b1424 0%,#0f2236 45%,#1b3550 100%)")
    c = w.get("color", "#FFD27A")
    return f"""
<div class=abs style="background:{bg}"></div>
<div class=abs style="background:radial-gradient(35% 18% at 50% 52%,{c}33,transparent 70%)"></div>
<svg class=center style="top:640px;margin:auto;display:block;filter:drop-shadow(0 0 18px {c}aa)" width="720" height="360" viewBox="0 0 720 360">
  <rect x="357" y="20" width="6" height="320" rx="3" fill="{c}"/><rect x="290" y="105" width="140" height="6" rx="3" fill="{c}"/>
</svg>
<div class=center style="top:1060px;padding:0 70px">
  <div style="font-family:'Playfair Display',serif;font-size:{w.get('size',50)}px;line-height:1.25;font-style:italic">{w['text']}</div>
  <div class=ref style="font-size:14px;margin-top:26px">{esc(w.get('ref',''))}</div>
</div>
<div class=grain></div>"""

def big_phrase(w):
    """Frase grande em serifa elegante, fundo claro ou escuro."""
    light = w.get("light", False)
    bg = w.get("bg", "linear-gradient(170deg,#f6efe4 0%,#efe2cf 55%,#e3cfb4 100%)" if light else "linear-gradient(170deg,#141018,#1e1626 60%,#2a1d2b)")
    col = "#3b2f25" if light else "#fff"
    acc = w.get("accent", "#B07A2A" if light else "#F5C35B")
    return f"""
<div class=abs style="background:{bg}"></div>
<div class=center style="top:{w.get('top',800)}px;padding:0 64px;color:{col}">
  <div class=cap style="font-size:15px;color:{acc};margin-bottom:34px">{esc(w.get('kicker',''))}</div>
  <div style="font-family:'Cormorant Garamond',serif;font-weight:500;font-size:{w.get('size',74)}px;line-height:1.08">{w['text']}</div>
  <div style="width:40px;height:2px;background:{acc};margin:38px auto 22px"></div>
  <div class=ref style="font-size:14px;color:{col}">{esc(w.get('ref',''))}</div>
</div>
<div class=grain style="opacity:{.12 if light else .07}"></div>"""

def hills(w):
    """Amanhecer com montes em camadas e uma cruz no alto do monte."""
    sky = w.get("sky", "linear-gradient(180deg,#1d2b5a 0%,#5b4a8a 38%,#e98a6b 62%,#ffd29a 74%)")
    l1, l2, l3 = w.get("hills", ("#3a2f55", "#2a2342", "#17132a"))
    return f"""
<div class=abs style="background:{sky}"></div>
<div class=abs style="background:radial-gradient(22% 10% at 50% 72%,rgba(255,240,200,.95),rgba(255,200,120,.35) 45%,transparent 75%)"></div>
<svg class=abs width="720" height="1560" viewBox="0 0 720 1560" preserveAspectRatio="none">
  <path d="M0 1180 C140 1120 260 1150 380 1110 C500 1070 600 1110 720 1080 L720 1560 L0 1560Z" fill="{l1}"/>
  <path d="M0 1270 C120 1230 230 1260 360 1225 C470 1195 600 1240 720 1210 L720 1560 L0 1560Z" fill="{l2}"/>
  <path d="M0 1350 C160 1310 300 1330 420 1300 C540 1270 640 1300 720 1290 L720 1560 L0 1560Z" fill="{l3}"/>
  <g fill="{l1}"><rect x="377" y="1010" width="7" height="110" rx="2"/><rect x="352" y="1040" width="57" height="7" rx="2"/></g>
</svg>
<div class=center style="top:{w.get('top',700)}px;padding:0 60px">
  <div style="font-family:'Playfair Display',serif;font-size:{w.get('size',52)}px;line-height:1.2;text-shadow:0 2px 24px rgba(0,0,0,.25)">{w['text']}</div>
  <div class=ref style="font-size:14px;margin-top:20px">{esc(w.get('ref',''))}</div>
</div>
<div class=grain></div>"""

def script_word(w):
    """Palavra em caligrafia sobre céu estrelado."""
    import random
    random.seed(w["id"])
    stars = "".join(
        f"<circle cx='{random.randint(0,720)}' cy='{random.randint(0,1560)}' r='{random.choice([.6,.8,1,1.3,1.7])}' fill='white' opacity='{random.uniform(.25,.95):.2f}'/>"
        for _ in range(220))
    bg = w.get("bg", "radial-gradient(120% 80% at 50% 30%,#1b2550 0%,#0b1030 55%,#05071a 100%)")
    return f"""
<div class=abs style="background:{bg}"></div>
<svg class=abs width="720" height="1560">{stars}</svg>
<div class=abs style="background:radial-gradient(45% 15% at 50% 62%,rgba(255,214,140,.18),transparent 70%)"></div>
<div class=center style="top:{w.get('top',850)}px">
  <div class=gold style="font-family:'Great Vibes',cursive;font-size:{w.get('size',150)}px;line-height:1.1;padding:0 20px">{esc(w['text'])}</div>
  <div class=cap style="font-size:17px;margin-top:24px;color:#FBE3AE">{esc(w.get('sub',''))}</div>
  <div class=ref style="font-size:13px;margin-top:16px">{esc(w.get('ref',''))}</div>
</div>
<div class=grain></div>"""

def rays(w):
    """Raios de luz saindo de trás de uma cruz sólida."""
    c1, c2 = w.get("colors", ("#2b1a0e", "#7a4a1c"))
    return f"""
<div class=abs style="background:radial-gradient(90% 60% at 50% 46%,{c2} 0%,{c1} 70%)"></div>
<div class=abs style="background:repeating-conic-gradient(from 0deg at 50% 46%,rgba(255,230,170,.10) 0deg 4deg,transparent 4deg 12deg);
  -webkit-mask:radial-gradient(60% 45% at 50% 46%,#000 0%,transparent 75%)"></div>
<div class=abs style="background:radial-gradient(18% 9% at 50% 46%,rgba(255,240,200,.9),transparent 70%)"></div>
<svg class=center style="top:560px;margin:auto;display:block" width="720" height="300" viewBox="0 0 720 300">
  <g fill="#fff4dc"><rect x="350" y="10" width="20" height="280" rx="3"/><rect x="295" y="80" width="130" height="20" rx="3"/></g>
</svg>
<div class=center style="top:1010px;padding:0 60px">
  <div class=cap style="font-size:{w.get('size',38)}px;letter-spacing:.2em;font-weight:800;color:#FFF4DC">{w['text']}</div>
  <div style="font-size:30px;font-style:italic;margin-top:18px;color:rgba(255,244,220,.85)">{esc(w.get('sub',''))}</div>
  <div class=ref style="font-size:13px;margin-top:18px">{esc(w.get('ref',''))}</div>
</div>
<div class=grain></div>"""

def bold_stack(w):
    """Tipografia moderna: palavras empilhadas, uma cheia e as outras em contorno."""
    bg = w.get("bg", "#0c0c0f")
    acc = w.get("accent", "#FFB020")
    lines = w["lines"]
    rows = "".join(
        f"<div style=\"font-size:{w.get('size',118)}px;line-height:.98;"
        + (f"color:{acc}" if i == w.get("fill", 0) else "color:transparent;-webkit-text-stroke:2px rgba(255,255,255,.85)")
        + f"\">{esc(t)}</div>" for i, t in enumerate(lines))
    return f"""
<div class=abs style="background:{bg}"></div>
<div class=abs style="background:radial-gradient(60% 30% at 50% 62%,{acc}22,transparent 70%)"></div>
<div class=center style="top:{w.get('top',820)}px;font-family:'Archivo Black',sans-serif;font-weight:400;letter-spacing:-.01em;text-transform:uppercase">{rows}
  <div class=ref style="font-size:14px;margin-top:34px">{esc(w.get('ref',''))}</div>
</div>
<div class=grain></div>"""

def dove(w):
    """Pomba (Espírito Santo) em traço fino com chamas suaves — bem pentecostal."""
    bg = w.get("bg", "linear-gradient(180deg,#0d1b2a 0%,#13324a 55%,#1d4a63 100%)")
    return f"""
<div class=abs style="background:{bg}"></div>
<div class=abs style="background:radial-gradient(40% 20% at 50% 50%,rgba(255,180,90,.25),transparent 70%)"></div>
<svg class=center style="top:560px;margin:auto;display:block;filter:drop-shadow(0 0 16px rgba(255,255,255,.5))" width="720" height="420" viewBox="0 0 720 420">
  <g fill="none" stroke="#fff" stroke-width="3.2" stroke-linecap="round" stroke-linejoin="round">
    <path d="M360 250 C330 200 250 170 170 190 C230 200 270 215 300 240"/>
    <path d="M360 250 C390 200 470 170 550 190 C490 200 450 215 420 240"/>
    <path d="M300 240 C320 280 400 280 420 240"/>
    <path d="M360 270 C350 300 340 320 330 340 M360 270 C370 300 380 320 390 340"/>
    <circle cx="360" cy="228" r="16"/>
  </g>
  <g fill="#FFB347" opacity=".9">
    <path d="M360 120 C345 95 352 70 360 52 C368 70 375 95 360 120Z"/>
    <path d="M318 135 C306 115 311 96 318 82 C325 96 330 115 318 135Z" opacity=".7"/>
    <path d="M402 135 C390 115 395 96 402 82 C409 96 414 115 402 135Z" opacity=".7"/>
  </g>
</svg>
<div class=center style="top:1040px;padding:0 70px">
  <div style="font-family:'Playfair Display',serif;font-size:{w.get('size',46)}px;line-height:1.25">{w['text']}</div>
  <div class=ref style="font-size:14px;margin-top:22px">{esc(w.get('ref',''))}</div>
</div>
<div class=grain></div>"""

STYLES = {f.__name__: f for f in [hebrew_name, cross_phrase, big_phrase, hills, script_word, rays, bold_stack, dove]}

# ---------------------------------------------------------------- catálogo

HE = "Nomes de Deus (hebraico)"
PT = "Versículos"
EN = "English"
MIN = "Minimalistas"

WALLS = [
    # Nomes de Deus em hebraico
    dict(id="jeova_jire", style="hebrew_name", cat=HE, he="יְהוָה יִרְאֶה", translit="Jeová Jiré", meaning="O Senhor proverá", ref="Gênesis 22.14"),
    dict(id="jeova_nissi", style="hebrew_name", cat=HE, he="יְהוָה נִסִּי", translit="Jeová Nissi", meaning="O Senhor é a minha bandeira", ref="Êxodo 17.15",
         bg="radial-gradient(120% 70% at 50% 40%,#3b1420 0%,#16070c 60%,#070204 100%)", glow="rgba(255,120,90,.22)"),
    dict(id="jeova_shalom", style="hebrew_name", cat=HE, he="יְהוָה שָׁלוֹם", translit="Jeová Shalom", meaning="O Senhor é paz", ref="Juízes 6.24",
         bg="radial-gradient(120% 70% at 50% 40%,#0f3a3a 0%,#071a1c 60%,#020909 100%)", glow="rgba(120,240,210,.18)"),
    dict(id="el_shaddai", style="hebrew_name", cat=HE, he="אֵל שַׁדַּי", translit="El Shaddai", meaning="Deus Todo-Poderoso", ref="Gênesis 17.1", size=170),
    dict(id="emanuel", style="hebrew_name", cat=HE, he="עִמָּנוּאֵל", translit="Emanuel", meaning="Deus conosco", ref="Isaías 7.14 · Mateus 1.23",
         bg="radial-gradient(120% 70% at 50% 40%,#1a2d55 0%,#0a1328 60%,#03060f 100%)", glow="rgba(140,180,255,.2)", size=160),
    dict(id="yeshua", style="hebrew_name", cat=HE, he="יֵשׁוּעַ", translit="Yeshua · Jesus", meaning="O Senhor salva", ref="Mateus 1.21", size=190,
         bg="radial-gradient(120% 70% at 50% 40%,#3a2a12 0%,#170f05 60%,#080502 100%)"),
    dict(id="ebenezer", style="hebrew_name", cat=HE, he="אֶבֶן הָעֵזֶר", translit="Ebenézer", meaning="Até aqui nos ajudou o Senhor", ref="1 Samuel 7.12",
         bg="radial-gradient(120% 70% at 50% 40%,#2c2c34 0%,#111116 60%,#050507 100%)", size=140),
    dict(id="el_roi", style="hebrew_name", cat=HE, he="אֵל רֳאִי", translit="El Roí", meaning="O Deus que me vê", ref="Gênesis 16.13", size=170,
         bg="radial-gradient(120% 70% at 50% 40%,#2d1b47 0%,#130a22 60%,#06030d 100%)", glow="rgba(210,160,255,.2)"),
    dict(id="jeova_rafa", style="hebrew_name", cat=HE, he="יְהוָה רֹפְאֶךָ", translit="Jeová Rafá", meaning="O Senhor que te sara", ref="Êxodo 15.26",
         bg="radial-gradient(120% 70% at 50% 40%,#123524 0%,#08180f 60%,#020805 100%)", glow="rgba(150,240,160,.18)", size=140),
    dict(id="jeova_rohi", style="hebrew_name", cat=HE, he="יְהוָה רֹעִי", translit="Jeová Rohi", meaning="O Senhor é o meu pastor", ref="Salmos 23.1"),
    dict(id="adonai", style="hebrew_name", cat=HE, he="אֲדֹנָי", translit="Adonai", meaning="Senhor", ref="Salmos 8.1", size=200,
         bg="linear-gradient(180deg,#000 0%,#121212 100%)"),
    dict(id="aleluia_he", style="hebrew_name", cat=HE, he="הַלְלוּיָהּ", translit="Aleluia", meaning="Louvai ao Senhor", ref="Salmos 150.6", size=170,
         bg="radial-gradient(120% 70% at 50% 40%,#3d2a06 0%,#1a1102 60%,#0a0601 100%)"),

    # Versículos e frases em português
    dict(id="deus_e_fiel", style="big_phrase", cat=PT, light=True, kicker="Lamentações 3.23", text="Deus<br>é fiel", size=120, ref="Grande é a tua fidelidade"),
    dict(id="ate_aqui", style="hills", cat=PT, text="Até aqui nos<br>ajudou o Senhor", ref="1 Samuel 7.12"),
    dict(id="meu_pastor", style="hills", cat=PT, text="O Senhor é o meu pastor,<br>nada me faltará", ref="Salmos 23.1", size=44,
         sky="linear-gradient(180deg,#0e3b4a 0%,#2c7a7b 40%,#9fd3c7 64%,#f6f2d8 76%)", hills=("#1f5a5a", "#164444", "#0c2b2b")),
    dict(id="tudo_posso", style="cross_phrase", cat=PT, text="Tudo posso naquele<br>que me fortalece", ref="Filipenses 4.13"),
    dict(id="gloria_a_deus", style="rays", cat=PT, text="Glória a Deus", sub="nas maiores alturas", ref="Lucas 2.14"),
    dict(id="maranata", style="script_word", cat=PT, text="Maranata", sub="Ora vem, Senhor Jesus", ref="Apocalipse 22.20"),
    dict(id="jesus_e_o_senhor", style="bold_stack", cat=PT, lines=["Jesus", "Cristo", "é o", "Senhor"], fill=0, size=104, ref="Filipenses 2.11"),
    dict(id="buscai_o_reino", style="big_phrase", cat=PT, kicker="Mateus 6.33", text="Buscai primeiro<br>o Reino de Deus", size=78,
         bg="linear-gradient(170deg,#0f1d17,#173326 60%,#21452f)", accent="#E8C46A", ref="e todas essas coisas vos serão acrescentadas"),
    dict(id="cheios_do_espirito", style="dove", cat=PT, text="Enchei-vos<br>do Espírito", ref="Efésios 5.18"),
    dict(id="ele_vive", style="cross_phrase", cat=PT, text="Ele vive.<br>O túmulo está vazio.", ref="Mateus 28.6",
         bg="linear-gradient(180deg,#24140f 0%,#4a2617 50%,#8a4a24 100%)", color="#FFE2A8"),
    dict(id="nao_temas", style="big_phrase", cat=PT, kicker="Isaías 41.10", text="Não temas,<br>porque eu sou<br>contigo", size=76,
         ref="Não te assombres, porque eu sou o teu Deus"),
    dict(id="sede_fortes", style="hills", cat=PT, text="Esforça-te<br>e tem bom ânimo", ref="Josué 1.9",
         sky="linear-gradient(180deg,#120c2a 0%,#3b1f5c 40%,#c0537a 63%,#ffb38a 75%)", hills=("#3a1d4a", "#2a1438", "#170a22")),

    # English
    dict(id="jesus_is_lord", style="bold_stack", cat=EN, lines=["Jesus", "is", "Lord"], fill=0, size=150, ref="Romans 10.9", accent="#F5C35B"),
    dict(id="be_still", style="big_phrase", cat=EN, light=True, kicker="Psalm 46.10", text="Be still,<br>and know<br>that I am God", size=80),
    dict(id="saved_by_grace", style="script_word", cat=EN, text="Saved by grace", sub="through faith", ref="Ephesians 2.8", size=96),
    dict(id="faith_over_fear", style="bold_stack", cat=EN, lines=["Faith", "over", "fear"], fill=0, size=150, bg="#0b1320", accent="#7CC4FF", ref="2 Timothy 1.7"),
    dict(id="it_is_finished", style="rays", cat=EN, text="It is finished", sub="John 19.30", colors=("#120d1c", "#3e2a5c")),
    dict(id="he_is_risen", style="hills", cat=EN, text="He is not here,<br>for He is risen", ref="Matthew 28.6"),
    dict(id="hallelujah", style="script_word", cat=EN, text="Hallelujah", sub="praise the Lord", ref="Psalm 150"),
    dict(id="the_lord_is_my_shepherd", style="cross_phrase", cat=EN, text="The Lord is my shepherd;<br>I shall not want", ref="Psalm 23.1",
         bg="linear-gradient(180deg,#0d0d10 0%,#18181e 100%)", color="#F5F5F5", size=44),

    # Minimalistas
    dict(id="cruz_ouro", style="cross_phrase", cat=MIN, text="", ref="", bg="linear-gradient(180deg,#050505,#121212)", color="#F5C35B"),
    dict(id="cruz_aurora", style="rays", cat=MIN, text="", sub="", colors=("#07131f", "#155e75")),
    dict(id="graca", style="big_phrase", cat=MIN, light=True, kicker="", text="graça", size=150, ref="Efésios 2.8",
         bg="linear-gradient(180deg,#f3f1ee,#e6e2dc)", accent="#9a8c7a"),
    dict(id="fe", style="big_phrase", cat=MIN, kicker="", text="fé", size=200, ref="Hebreus 11.1",
         bg="linear-gradient(180deg,#0a0a0a,#151515)", accent="#FFB020"),
]

META = {  # títulos e subtítulos que aparecem no app
    "jeova_jire": ("Jeová Jiré", "O Senhor proverá"), "jeova_nissi": ("Jeová Nissi", "O Senhor é a minha bandeira"),
    "jeova_shalom": ("Jeová Shalom", "O Senhor é paz"), "el_shaddai": ("El Shaddai", "Deus Todo-Poderoso"),
    "emanuel": ("Emanuel", "Deus conosco"), "yeshua": ("Yeshua", "Jesus — o Senhor salva"),
    "ebenezer": ("Ebenézer", "Até aqui nos ajudou o Senhor"), "el_roi": ("El Roí", "O Deus que me vê"),
    "jeova_rafa": ("Jeová Rafá", "O Senhor que te sara"), "jeova_rohi": ("Jeová Rohi", "O Senhor é o meu pastor"),
    "adonai": ("Adonai", "Senhor"), "aleluia_he": ("Aleluia (hebraico)", "Louvai ao Senhor"),
    "deus_e_fiel": ("Deus é fiel", "Lamentações 3.23"), "ate_aqui": ("Até aqui", "1 Samuel 7.12"),
    "meu_pastor": ("O Senhor é o meu pastor", "Salmos 23"), "tudo_posso": ("Tudo posso", "Filipenses 4.13"),
    "gloria_a_deus": ("Glória a Deus", "Lucas 2.14"), "maranata": ("Maranata", "Ora vem, Senhor Jesus"),
    "jesus_e_o_senhor": ("Jesus Cristo é o Senhor", "Filipenses 2.11"), "buscai_o_reino": ("Buscai o Reino", "Mateus 6.33"),
    "cheios_do_espirito": ("Enchei-vos do Espírito", "Efésios 5.18"), "ele_vive": ("Ele vive", "Mateus 28.6"),
    "nao_temas": ("Não temas", "Isaías 41.10"), "sede_fortes": ("Esforça-te", "Josué 1.9"),
    "jesus_is_lord": ("Jesus is Lord", "Romans 10.9"), "be_still": ("Be still", "Psalm 46.10"),
    "saved_by_grace": ("Saved by grace", "Ephesians 2.8"), "faith_over_fear": ("Faith over fear", "2 Timothy 1.7"),
    "it_is_finished": ("It is finished", "John 19.30"), "he_is_risen": ("He is risen", "Matthew 28.6"),
    "hallelujah": ("Hallelujah", "Psalm 150"), "the_lord_is_my_shepherd": ("The Lord is my shepherd", "Psalm 23"),
    "cruz_ouro": ("Cruz dourada", "Minimalista"), "cruz_aurora": ("Cruz e luz", "Minimalista"),
    "graca": ("Graça", "Minimalista claro"), "fe": ("Fé", "Minimalista escuro"),
}


def render(w, tmp):
    body = STYLES[w["style"]](w)
    fit = "<script>document.fonts.ready.then(()=>document.querySelectorAll('.fit').forEach(e=>{let s=parseFloat(e.style.fontSize);while(e.scrollWidth>600&&s>40){s-=4;e.style.fontSize=s+'px'}}))</script>"
    doc = f"<!doctype html><html><head><meta charset=utf-8><link href='{FONTS}' rel=stylesheet><style>{BASE_CSS}</style></head><body>{body}{fit}</body></html>"
    page = pathlib.Path(tmp) / f"{w['id']}.html"
    page.write_text(doc, encoding="utf-8")
    OUT.mkdir(parents=True, exist_ok=True)
    png = pathlib.Path(tmp) / f"{w['id']}.png"
    subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars", f"--user-data-dir={tmp}\\profile",
                    f"--window-size={W},{H}", "--force-device-scale-factor=2", "--virtual-time-budget=8000",
                    f"--screenshot={png}", page.as_uri()], check=True, capture_output=True, timeout=120)
    from PIL import Image
    Image.open(png).convert("RGB").save(OUT / f"{w['id']}.jpg", quality=90, optimize=True, progressive=True)
    print("ok", w["id"])


if __name__ == "__main__":
    only = set(sys.argv[1:])
    with tempfile.TemporaryDirectory() as tmp:
        for w in WALLS:
            if not only or w["id"] in only:
                render(w, tmp)
    # Metadados para o index.py
    meta = {w["id"]: {"category": w["cat"], "title": META[w["id"]][0], "subtitle": META[w["id"]][1]} for w in WALLS}
    (ROOT / "wallpapers" / "typographic.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1), encoding="utf-8")
