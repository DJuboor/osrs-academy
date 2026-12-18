"""The site's mails in the site's look (config.yaml `mail: {style: html}`).

Each mail carries an HTML part in the website's look (static/site.css): the dark
page, the bar with the name in yellow, a stone-grey panel, yellow title, white text with the game's black shadow,
orange links, the dim footer; the game's font where a mail program loads fonts, the site's fallback (Trebuchet MS)
elsewhere. A line that is only a link becomes a button, with the link under it to copy. The plain text stays as the
first part, word for word, for programs that show no HTML.

The HTML is made from the mail's own text (serve.py MAILS), so the wording has one source and a new kind of mail is
dressed without a change here. Everything from the text is escaped. No picture, no tracking, nothing loaded from
anywhere but the site's own two font files."""
import html
import re
from urllib.parse import urlsplit

BG, BAR, LINE, PANEL, EDGE = "#14110d", "#0c0a08", "#3b3124", "#50545f", "#2b2d33"
TEXT, DIM, YELLOW, ORANGE = "#ffffff", "#c8bfa8", "#ffff00", "#ff981f"
FONT = "RuneScape, 'Trebuchet MS', Verdana, sans-serif"
SHADOW = "text-shadow:1px 1px 0 #000000;"
URL = re.compile(r"https?://[^\s<>\"']+")
BUTTONS = {"/reset": "Set a new password", "/confirm": "Confirm this email"}
FOOT = ("You are getting this because this address is the recovery email of a {brand} account.",
        "A fan-run world on open source code. Not affiliated with or endorsed by Jagex.")


def _link(url: str, label: str = "") -> str:
    return f'<a href="{html.escape(url, quote=True)}" style="color:{ORANGE};text-decoration:none;word-break:break-all;">{html.escape(label or url)}</a>'


def _button(url: str, brand: str) -> str:
    label = BUTTONS.get(urlsplit(url).path, f"Open {brand}")
    return (f'<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:18px 0 10px 0;"><tr>'
            f'<td bgcolor="#1c1b1f" style="background:#1c1b1f;border:2px solid #8a826c;">'
            f'<a href="{html.escape(url, quote=True)}" style="display:inline-block;padding:11px 26px;font-family:{FONT};font-size:17px;font-weight:700;color:{YELLOW};text-decoration:none;{SHADOW}">{html.escape(label)}</a>'
            f'</td></tr></table>'
            f'<p style="margin:0 0 6px 0;font-size:13px;line-height:1.4;color:{DIM};">Or copy this link into your browser:<br>{_link(url)}</p>')


def _line(line: str) -> str:
    """One line of the mail's text as HTML: escaped, its links made links."""
    out, at = [], 0
    for m in URL.finditer(line):
        out += [html.escape(line[at:m.start()]), _link(m.group())]
        at = m.end()
    return "".join(out) + html.escape(line[at:])


def page(subject: str, text: str, brand: str) -> str:
    """The HTML part of a mail with [subject] and the plain [text], under the site's name [brand]."""
    blocks, site = [], ""
    for para in re.split(r"\n\s*\n", text.strip()):
        rows = []
        for line in para.split("\n"):
            line = line.strip()
            if URL.fullmatch(line):
                site = site or "{0.scheme}://{0.netloc}".format(urlsplit(line))
                if rows:
                    blocks.append(f'<p style="margin:0 0 12px 0;">{"<br>".join(rows)}</p>')
                    rows = []
                blocks.append(_button(line, brand))
            elif line:
                rows.append(_line(line))
        if rows:
            blocks.append(f'<p style="margin:0 0 12px 0;">{"<br>".join(rows)}</p>')
    found = URL.search(text)
    site = site or ("{0.scheme}://{0.netloc}".format(urlsplit(found.group())) if found else "")
    fonts = (f"@font-face{{font-family:RuneScape;src:url({site}/font/RuneScape-Plain-12.ttf) format('truetype');}}"
             f"@font-face{{font-family:RuneScape;font-weight:700;src:url({site}/font/RuneScape-Bold-12.ttf) format('truetype');}}") if site.startswith("https://") else ""
    head = f'<a href="{html.escape(site, quote=True)}" style="color:{YELLOW};text-decoration:none;">{html.escape(brand)}</a>' if site else html.escape(brand)
    first = html.escape(re.split(r"\n\s*\n", text.strip())[0].replace("\n", " "))
    return f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="dark"><meta name="supported-color-schemes" content="dark">
<title>{html.escape(subject)}</title>
<style>{fonts}a:hover{{color:{YELLOW} !important;}}</style></head>
<body style="margin:0;padding:0;background:{BG};">
<div style="display:none;max-height:0;overflow:hidden;opacity:0;color:{BG};">{first}</div>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" bgcolor="{BG}" style="background:{BG};"><tr><td align="center" style="padding:0 12px 28px 12px;">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="max-width:560px;font-family:{FONT};color:{TEXT};">
<tr><td bgcolor="{BAR}" style="background:{BAR};border-bottom:1px solid {LINE};padding:12px 18px;font-size:20px;font-weight:700;color:{YELLOW};{SHADOW}">{head}</td></tr>
<tr><td style="height:22px;line-height:22px;font-size:0;">&nbsp;</td></tr>
<tr><td bgcolor="{PANEL}" style="background:{PANEL};border:2px solid {EDGE};border-radius:14px;padding:24px 26px 18px 26px;font-size:16px;line-height:1.45;color:{TEXT};{SHADOW}">
<h1 style="margin:0 0 16px 0;font-family:{FONT};font-size:26px;line-height:1.15;font-weight:700;color:{YELLOW};">{html.escape(subject)}</h1>
{chr(10).join(blocks)}
</td></tr>
<tr><td style="padding:18px 10px 0 10px;border-top:0;font-size:13px;line-height:1.45;color:{DIM};text-align:center;">{html.escape(FOOT[0].format(brand=brand))}<br>{html.escape(FOOT[1])}</td></tr>
</table></td></tr></table></body></html>
"""


def dress(message, subject: str, text: str, brand: str) -> None:
    """Gives [message] (its plain text already set) the HTML part beside it; a mail that cannot be dressed goes plain."""
    try:
        message.add_alternative(page(subject, text, brand), subtype="html")
    except Exception:  # never the reason a reset link is not sent
        pass
