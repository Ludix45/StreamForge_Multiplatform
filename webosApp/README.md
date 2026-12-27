# StreamForge per LG webOS (v1.0.0)

App TV 10-foot nativa (pacchetto `.ipk`) per TV LG webOS.

## Funzionalità
- UI progettata per schermi TV (`1920x1080`) con navigazione spaziale a telecomando (frecce, OK/Invio, tasto Indietro LG `461`, tasti Play/Pausa/Stop/RW/FF).
- Design system `mobile-app-ui-design` (60/30/10 Obsidian/Slate/Forge Orange, griglia 8pt, focus ring con zoom fluido).
- Multilingua: Italiano, English, Español, Français.
- Doppia sorgente:
  1. **Server StreamForge** (es. `webApp/` self-hosted): catalogo completo, ricerca, stagioni/episodi, riproduzione HLS.
  2. **Modalità TMDB + Link Diretto**: esplora film/serie di tendenza, azione, commedia, ricerca, trame e riproduci qualsiasi URL HLS `.m3u8` / MP4.
- Preferiti, Continua a guardare e salvataggio progressi in `localStorage`.

## Installazione su LG webOS TV
1. Installa **Developer Mode** dallo LG Content Store e abilita il Dev Mode + Key Server sulla TV.
2. Usa **webOS Dev Manager** (PC) oppure la CLI ufficiale:
   ```bash
   npm install -g @webos-tools/cli
   ares-install --device <nome-tv> com.streamforge.webos_1.0.0_all.ipk
   ares-launch --device <nome-tv> com.streamforge.webos
   ```

## Build locale del pacchetto `.ipk`
```bash
./webosApp/build-ipk.sh
```
