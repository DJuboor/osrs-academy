"""The site's mails in its look (mailstyle.py, `mail: {style: html}`)."""
import serve


class Smtp:
    sent = []

    def __init__(self, host, port, timeout=None):
        pass

    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False

    def starttls(self, context=None):
        pass

    def login(self, user, password):
        pass

    def send_message(self, m):
        Smtp.sent.append(m)


def test_a_styled_mail_is_the_plain_text_first_and_the_sites_look_under_its_name():
    # Given a sender with the html style under the site's own name
    Smtp.sent = []
    mail = serve.Mail({"backend": "smtp", "host": "smtp.example", "from": "no-reply@example.org", "name": "Rooscape", "style": "html"}, smtp=Smtp)
    subject, text = serve.MAILS["reset"]
    text = text.format(name="Bramble", site="https://example.org", token="t0k")
    # When a reset link is mailed
    mail.send("to@example.org", subject.format(brand="Rooscape"), text)
    m = Smtp.sent[-1]
    # Then the plain words go first, the site's look second, with the link as a button, all under the site's name
    plain, dressed = m.get_payload()
    assert plain.get_content().strip() == text.strip() and dressed.get_content_type() == "text/html"
    assert ">Set a new password</a>" in dressed.get_content() and "Rooscape" in dressed.get_content()
    assert m["From"] == "Rooscape <no-reply@example.org>" and m["Subject"] == "Reset your Rooscape password"


def test_without_the_style_a_mail_is_plain_text():
    Smtp.sent = []
    serve.Mail({"backend": "smtp", "host": "smtp.example", "from": "no-reply@example.org"}, smtp=Smtp).send("to@example.org", "Subject", "Words.")
    assert Smtp.sent[-1].get_content_type() == "text/plain" and Smtp.sent[-1]["From"] == "OSRS Academy <no-reply@example.org>"
