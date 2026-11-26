# Trascrivi

App Android minuscola (~28 KB) che trascrive i messaggi vocali di WhatsApp — o qualsiasi altro audio — usando Gemini.

Condividi un vocale verso l'app e compare una finestra sopra WhatsApp con il testo, pronto da copiare.

## Come funziona

1. In WhatsApp tieni premuto un vocale → **Condividi** → **Trascrivi**
2. L'app invia l'audio a Gemini (Flash-Lite, con Flash come riserva se il server è sovraccarico)
3. In pochi secondi la trascrizione appare in una finestra con i pulsanti **Copia** e **Chiudi**

La lingua viene riconosciuta automaticamente.

## Requisiti

- Android 8.0 o superiore
- Una chiave API di Gemini, gratuita: [aistudio.google.com](https://aistudio.google.com) → *Get API key*

Al primo avvio l'app chiede la chiave e la salva solo sul telefono. Per cambiarla basta riaprire l'app dall'icona.

## Compilare

Serve l'Android SDK (ad esempio quello installato da Android Studio) e un JDK 17 o superiore.

```sh
./gradlew assembleRelease
```

L'APK si trova in `app/build/outputs/apk/release/app-release.apk`.

La build release è firmata con la chiave di debug, così si installa direttamente senza configurare nulla. Va bene per uso personale; per distribuirla su Play Store serve una chiave di firma propria.

## Limiti e privacy

- **Piano gratuito:** Gemini ha un limite di richieste al minuto e al giorno. Superato il limite, l'app prova il modello di riserva (che ha una quota separata) e altrimenti mostra l'errore. Senza fatturazione attiva non si paga mai nulla.
- **Privacy:** l'audio viene inviato ai server di Google. Sul piano gratuito Google può usare i contenuti per migliorare i propri servizi: tienilo presente, visto che i vocali contengono la voce di altre persone.
- Serve una connessione internet.

## Struttura

Tutto il codice è in [`MainActivity.kt`](app/src/main/java/dev/audiotranscriber/MainActivity.kt): nessuna libreria esterna, solo le API di Android.

## Licenza

[MIT](LICENSE)
