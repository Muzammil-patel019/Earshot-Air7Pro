# Build Earshot.spec first: the installer carries the finished app.
import sys

sys.path.insert(0, SPECPATH)
from version_resource import version_resource

a = Analysis(
    ["setup_wizard.py"],
    datas=[
        ("dist/Earshot.exe", "."),
        ("EqualizerAPO-x64-1.4.2.exe", "."),
        ("app_icon.ico", "."),
        ("ui/web", "ui/web"),
    ],
    hiddenimports=["clr"],
    excludes=["tkinter"],
)
exe = EXE(
    PYZ(a.pure),
    a.scripts,
    a.binaries,
    a.datas,
    name="Earshot Setup",
    console=False,
    upx=False,
    icon="app_icon.ico",
    version=version_resource("Earshot Setup"),
)
