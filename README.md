# Audio Tag Editor

Android-приложение для редактирования метаданных аудиофайлов **MP3, FLAC, OGG и OPUS**.

## Возможности
- Чтение существующих стандартных и дополнительных тегов.
- Редактирование значений и добавление собственных метатегов.
- Добавление и замена встроенной обложки.
- Просмотр технических свойств аудиофайла.
- Сохранение результата в системную папку **Download** под исходным именем файла.
- Предыдущий экспорт с тем же именем заменяется после успешного сохранения нового.
- Аудиопоток не перекодируется; изменяются только метаданные.

Файл-источник не перезаписывается: приложение работает с временной копией и сохраняет готовый результат в Download.

## Технологии
- Kotlin, Jetpack Compose, Material 3
- AndroidTagLib 1.0.2 для чтения и записи тегов и обложек
- Min SDK 29 (Android 10), ABI: arm64-v8a
- JDK 17, Android Gradle Plugin 8.7.3, Gradle 8.9

## Сборка
Открой проект в Android Studio с Android SDK 35 или выполни:

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

GitHub Actions собирает Debug и Release APK при push в main/master и публикует их как workflow artifact.

Библиотека метаданных: [AndroidTagLib](https://github.com/AmanRajAryan/AndroidTagLib).
