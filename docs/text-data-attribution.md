# Quran text and translation attribution

The offline Quran bundle in `app/src/main/assets/quran/` is derived from the public `risan/quran-json` dataset: https://github.com/risan/quran-json

The dataset repository is licensed CC BY-SA 4.0. Individual source texts retain their own attribution and terms; the original repository explicitly documents these distinctions in its README and source metadata.

## Included editions

- **Arabic** — Uthmani script from the Tanzil dataset snapshot. The upstream dataset identifies Tanzil as CC BY 3.0 and requires verbatim redistribution. Do not edit the Arabic text. Source: https://tanzil.net
- **Russian** — translation by G. S. Sablukov. The upstream quran-json project lists Sablukov among its public-domain translations.
- **English** — Saheeh International edition distributed via QuranEnc, catalogue version 1.1.2, issued by Noor International Center. QuranEnc text is republished verbatim with the edition credit and version in accordance with the dataset's stated republishing terms. Source: https://quranenc.com

The app does not intentionally alter the ayah text. The chapter metadata provides names and verse counts. The application is a reading companion and does not replace scholarly interpretation or a printed mushaf.

Before public distribution, review source terms and attribution requirements against the exact upstream revisions bundled in the APK. If a translation provider changes its licence or terms, update or replace the edition accordingly.
