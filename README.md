<p align="center"><img src="docs/icon.svg" width="120" alt="YoloWeather"></p>

<h1 align="center">YoloWeather</h1>

<p align="center">Погода, которая прячет твоё место среди чужих городов</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android: 10+">
</p>

<p align="center"><a href="https://yolo.pyfold.org"><b>Скачать APK</b></a></p>

<p align="center">
  <img src="docs/screens/home.webp" width="24%" alt="Главная">
  <img src="docs/screens/night.webp" width="24%" alt="Ночь">
  <img src="docs/screens/plans.webp" width="24%" alt="Планы">
  <img src="docs/screens/privacy.webp" width="24%" alt="Приватность">
</p>

Крупно, плотно, округло. Kotlin и Compose, без аккаунта, рекламы, аналитики и сервисов Google.

## Возможности

- **Машина времени:** палец на графике меняет час, а с ним небо, температуру и подробности
- **Лучшее время** для прогулки, бега, стирки, мойки машины, шашлыков, фото и звёзд; считается на телефоне
- **Что надеть** с поправкой «мёрзну» или «жарко»
- **Спор моделей:** ECMWF, GFS и ICON рядом
- **Под себя:** виджет, предупреждения, цвет по погоде, порядок карточек, форма солнца

## Приватность

- **Приманки:** координаты округляются и уходят вместе с чужими городами. Набор для места постоянный, иначе повторяющаяся точка выдала бы себя. IP-адрес сервер всё равно видит
- **Журнал сети:** каждый запрос с адресом и координатами

## Сборка

```bash
./gradlew :app:assembleDebug
```

Недостающие значки рисует `tools/icons.py`.

## Данные

Погода: [Open-Meteo](https://open-meteo.com), CC BY 4.0, некоммерческое использование.
