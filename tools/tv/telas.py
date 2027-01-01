#!/usr/bin/env python3
"""Writes the test's pictures in the log, small, as text: "TELA <name> <base64 JPEG>"."""
import base64, glob, io
from PIL import Image
for f in sorted(glob.glob("telas/*.png")):
    try:
        im = Image.open(f).convert("RGB")
    except Exception:
        continue
    im.thumbnail((960, 540))
    b = io.BytesIO()
    im.save(b, "JPEG", quality=62)
    print("TELA %s %s" % (f.split("/")[-1][:-4], base64.b64encode(b.getvalue()).decode()))
