# Receta de PyInstaller: junta Python, GTK 3 y la app en una carpeta que no necesita nada más.
import os

PC = os.path.dirname(SPECPATH)

a = Analysis(
    [os.path.join(PC, "reproductor.py")],
    pathex=[PC],
    datas=[(os.path.join(PC, "interfaz.css"), "."),
           (os.path.join(PC, "fuentes"), "fuentes"),
           (os.path.join(PC, "arte"), "arte")],
    hiddenimports=["cairo", "gi._gi_cairo", "gi.repository.PangoCairo"],
    hooksconfig={"gi": {"icons": ["Adwaita"], "themes": ["Adwaita"], "languages": ["es"],
                        "module-versions": {"Gtk": "3.0", "Gdk": "3.0"}}},
    excludes=["gi.repository.Secret", "tkinter", "PIL", "numpy"],
)
pyz = PYZ(a.pure)
exe = EXE(pyz, a.scripts, exclude_binaries=True, name="kumikiTV", console=False,
          icon=os.path.join(PC, "arte", "kumikitv.ico"), upx=False)
coll = COLLECT(exe, a.binaries, a.datas, name="kumikiTV", upx=False)
