# ♟ PlentyChess Android

![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin)
![C++](https://img.shields.io/badge/engine-C%2B%2B17-00599C?logo=cplusplus)
![License](https://img.shields.io/badge/license-GPL--3.0-blue)
![Build](https://github.com/YOUR_GITHUB_USER/YOUR_REPO/actions/workflows/build-apk.yml/badge.svg)
![Release](https://img.shields.io/github/v/release/YOUR_GITHUB_USER/YOUR_REPO)

Шахматное приложение для Android на Kotlin + Jetpack Compose с нативным
UCI-движком **[PlentyChess](https://github.com/Yoshie2000/PlentyChess)**
(b-v8.0.0), собираемым под arm64 через Android NDK.

> Замените `YOUR_GITHUB_USER/YOUR_REPO` в бейджах выше на свой репозиторий.

## Возможности

- Интерактивная доска: подсветка последнего хода и шаха, точки возможных ходов,
  tap-to-move, переворот доски, игра за белых/чёрных.
- **Eval bar** — вертикальная полоса перевеса в реальном времени.
- Стрелка лучшего хода (кнопка «Подсказка»).
- **MultiPV** — несколько лучших линий анализа с оценкой и PV под доской.
- Статистика движка: текущая глубина (depth), NPS.
- История ходов (упрощённый SAN), экспорт/импорт **FEN**, экспорт **PGN**.
- Отмена хода, режим свободного анализа (ходить за обе стороны).
- 6 уровней сложности, от «Новичка» до «Максимума».

### ⚠️ Важное техническое ограничение

PlentyChess — движок без встроенного ограничения силы (`UCI_LimitStrength` /
`UCI_Elo`, как в Stockfish, **в нём нет**). Поэтому 6 уровней сложности
реализованы на уровне приложения (`EngineDifficulty.kt`):
ограничение времени/глубины поиска + вероятностный выбор не самой сильной
линии из MultiPV для нижних рангов. Это приближение, а не официальная
калибровка Эло — конкретные значения ELO в UI ориентировочные.

Правила хода (генерация легальных ходов, рокировка, взятие на проходе,
превращение, мат/пат) реализованы отдельным лёгким Kotlin-модулем
(`chess/ChessBoard.kt`): движок PlentyChess используется только для анализа и
выбора хода, а не для определения легальности — так интерфейс мгновенно
подсвечивает возможные ходы без обращения к движку.

## Структура проекта

```
app/src/main/java/com/plentychess/android/
  chess/     — независимые от движка правила шахмат (легальные ходы, FEN, SAN)
  engine/    — обёртка над UCI-процессом PlentyChess + эмуляция уровней сложности
  ui/        — Jetpack Compose: доска, eval bar, MultiPV, экран игры
scripts/build_engine.sh   — локальная сборка нативного движка под Android NDK
.github/workflows/
  unpack-engine.yml — скачивает исходники PlentyChess (тег b-v8.0.0) + сеть NNUE
  build-apk.yml     — собирает движок (NDK) → собирает APK (Gradle) → релиз
```

## Сборка APK через GitHub Actions

1. Создайте публичный репозиторий и запушьте в него этот проект.
2. Workflow соберётся автоматически при пуше в `main`, по тегу (`v1.0.0`) или
   вручную (**Actions → Build APK → Run workflow**).
3. Готовый `.apk` — во вкладке **Actions** (Artifacts) или, для тегов, в
   **Releases**.

```bash
git init
git add .
git commit -m "Initial PlentyChess Android project"
git branch -M main
git remote add origin https://github.com/YOUR_GITHUB_USER/YOUR_REPO.git
git push -u origin main

# Релиз с публикацией APK:
git tag v1.0.0
git push origin v1.0.0
```

## Локальная сборка

Нужны: Android Studio (SDK + NDK 26+), JDK 17, `git`, `make`, `curl`.

```bash
# 1. Собрать нативный движок (клонирует PlentyChess, качает сеть NNUE, компилирует под arm64)
export ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/27.2.12479018
./scripts/build_engine.sh

# 2. Собрать APK
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Лицензия

Приложение распространяется как пример интеграции. Движок
**PlentyChess** лицензирован по **GPL-3.0** — см.
[оригинальный репозиторий](https://github.com/Yoshie2000/PlentyChess) и файл
`LICENSE` внутри `engine-src/` после сборки. При распространении APK,
включающего скомпилированный PlentyChess, соблюдайте условия GPL-3.0
(публикация исходного кода движка/патчей, уведомление о лицензии и т. д.).
