<p align="center">
  <picture>
    <source media="(prefers-color-scheme: light)" srcset="img/lektornia_banner_light.png">
    <img src="img/lektornia_banner.png" alt="Lektornia" width="100%">
  </picture>
</p>

<p align="center">
  <a href="https://github.com/Konsolownia/lektornia/releases/latest">Pobierz</a> ·
  <a href="https://gamereader.pl/">GameReader</a>
</p>

Lektornia czyta napisy z gier po polsku, na głos, gdy grasz na telewizorze. Telefon podłącza się do
PlayStation, sam rozpoznaje grę i puszcza nagrania z paczek [GameReadera](https://gamereader.pl/).
Ty grasz padem jak zwykle, a telefon leży obok i gada :p

## Jak zacząć

Potrzebujesz telefonu z Androidem 9 lub nowszym i **drugiego konta PSN** (darmowe wystarczy). Gdy
podłączysz telefon kontem, na którym grasz, konsola rozłączy Ci pada.

1. Dodaj drugie konto na konsoli i włącz dla niego Grę zdalną.
2. Zaloguj je w Lektornii i wybierz **Podłącz telefon**.
3. Weź pada, naciśnij PS i wróć na swoje konto.
4. Włącz napisy w grze i graj.

Konsola czasem wyrzuca takie drugie konto
([tu ktoś to opisał](https://github.com/chiaki-ng/chiaki-ng/issues/449)), dlatego aplikacja łączy się
ponownie sama.

## Co jeszcze potrafi

- **Kamera**: skieruj telefon na telewizor, a przeczyta napisy z dowolnej konsoli albo PC.
- **Wygaś ekran**: ekran robi się czarny, a lektor czyta dalej.
- **Lektorzy**: paczki pobierasz w aplikacji albo dodajesz z pliku.

## Budowanie

Potrzebujesz JDK 17 lub nowszego i Android SDK 37.

```sh
./gradlew assembleRelease
```

Biblioteka do połączenia z konsolą jest już w repo. Żeby zbudować ją od nowa, połóż obok repo folder
`chiaki-ng` i uruchom (potrzebny Docker):

```sh
docker build -t chiaki-android-build native
native/build.sh
```

## Licencja

[GNU AGPLv3](LICENSE). Połączenie z konsolą pochodzi z [chiaki-ng](https://github.com/chiaki-ng/chiaki-ng)
(AGPL-3.0), a część czytnika z GameReadera 0.9.5 (GPL-3.0). Tekst rozpoznaje Google ML Kit, który nie
jest open source. Paczki głosowe należą do ich autorów.

To nieoficjalny projekt, niezwiązany z Sony ani z GameReaderem.
