package com.gordillo.modos;

import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Boton del panel de notificaciones: alterna modo juego / modo ahorro. */
public class ModeTile extends TileService {
    @Override public void onStartListening() { refrescar(); }

    @Override public void onClick() {
        boolean juego = Modes.JUEGO.equals(Modes.actual(this));
        Modes.aplicar(this, juego ? Modes.AHORRO : Modes.JUEGO);
        refrescar();
    }

    private void refrescar() {
        Tile t = getQsTile();
        if (t == null) return;
        String modo = Modes.actual(this);
        boolean juego = Modes.JUEGO.equals(modo);
        t.setIcon(Icon.createWithResource(this, Ui.icono(modo)));
        t.setLabel(juego ? "Juego" : Modes.NOCHE.equals(modo) ? "Noche" : "Ahorro");
        t.setSubtitle(juego ? "Toca para ahorrar" : "Toca para jugar");
        t.setContentDescription(Ui.nombre(modo));
        t.setState(juego ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }
}
