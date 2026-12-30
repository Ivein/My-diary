<p align="center"><img src="fastlane/metadata/android/en-US/images/icon.png" width="96" alt="My diary"></p>
<h1 align="center">My diary</h1>
<p align="center">Личный дневник для Android. Пишите без интернета, отмечайте настроение и находите записи в календаре.</p>
<p align="center"><a href="https://github.com/Ivein/My-diary/releases/download/v2.8.0-beta1/My-diary-2.8.0-beta1-fdroid.apk"><strong>Скачать APK</strong></a> &nbsp; · &nbsp; <a href="https://github.com/Ivein/My-diary/releases/tag/v2.8.0-beta1">О выпуске</a> &nbsp; · &nbsp; <a href="README.md">English</a></p>
<p align="center"><sub>Android 8.0+ &nbsp; · &nbsp; 2.8.0-beta1 &nbsp; · &nbsp; 42 МБ &nbsp; · &nbsp; Apache-2.0</sub></p>

<p align="center">
  <img src="fastlane/metadata/android/ru-RU/images/phoneScreenshots/1.png" width="31%" alt="Лента с настроениями и тегами">
  <img src="fastlane/metadata/android/ru-RU/images/phoneScreenshots/2.png" width="31%" alt="Календарь настроений">
  <img src="fastlane/metadata/android/ru-RU/images/phoneScreenshots/3.png" width="31%" alt="Чтение записи в ночной теме">
</p>

<details>
<summary>Ещё скриншоты</summary>

<p align="center">
  <img src="fastlane/metadata/android/ru-RU/images/phoneScreenshots/4.png" width="31%" alt="Запись «Утро у озера»">
  <img src="fastlane/metadata/android/ru-RU/images/phoneScreenshots/5.png" width="31%" alt="Статистика записей и настроений">
  <img src="fastlane/metadata/android/ru-RU/images/phoneScreenshots/6.png" width="31%" alt="Дневник в ночной теме">
</p>

</details>

## Что можно делать

- **Вести дневник.** Запишите короткую мысль или длинную историю. Добавьте фотографии, разместите стикеры на странице и выберите настроение.
- **Возвращаться к воспоминаниям.** Найдите нужную фразу, нажмите на тег или выберите дату в календаре. В статистике видно, как часто вы пишете.
- **Перенести записи.** Выберите TXT и PDF в мастере переноса и проверьте результат в предпросмотре перед импортом.

## Установка и обновление

1. [Скачайте подписанный APK](https://github.com/Ivein/My-diary/releases/download/v2.8.0-beta1/My-diary-2.8.0-beta1-fdroid.apk) на телефон. Архивы исходного кода нужны только для разработки.
2. Откройте файл и нажмите **«Установить»** или **«Обновить»**. Если Android попросит разрешение на установку из этого источника, дайте его приложению, в котором открыли файл. После установки разрешение можно отключить.
3. При первом запуске создайте PIN или восстановите зашифрованную копию. Дневник поддерживает русский и английский языки. В Android 13 и новее язык можно выбрать отдельно для приложения.

Перед обновлением сохраните зашифрованную копию. Если Android сообщает о конфликте подписей, не удаляйте установленный дневник, пока не проверите восстановление на другом устройстве.

## Конфиденциальность и резервные копии

Регистрация и сервисы Google Play не требуются. Дневник хранится на устройстве в зашифрованной базе SQLCipher. Копию можно сохранить в файл, передать в облачное приложение через Android или отправить на свой сервер WebDAV.

По умолчанию копии сохраняются в формате .db. Чтобы дополнительно защитить новые ручные и автоматические копии .mydiary, выберите **Настройки → Резервные копии → Задать пароль**.

**Для восстановления .mydiary нужны и PIN, и отдельный пароль, действовавшие при создании копии. Для старых .db достаточно исходного PIN.**

Пароль от 12 символов обрабатывается с помощью Argon2id. XChaCha20-Poly1305 шифрует копию и проверяет её целостность. Для автоматических копий Android Keystore защищает производный ключ. Сам пароль приложение не сохраняет.

Смена пароля не меняет старые файлы. Перед удалением предыдущей копии проверьте новую без замены дневника. Защита копий не распространяется на синхронизацию, PDF и Markdown. [Описание формата](docs/backup-v1.md).

Это бета-версия `dev.mydiary.fdroid`, подписанная разработчиком. Она распространяется через GitHub Releases. В основном каталоге F-Droid её пока нет. У варианта `play` отдельное хранилище. Для переноса записей между версиями используйте зашифрованную копию.

[Контрольная сумма SHA-256](https://github.com/Ivein/My-diary/releases/download/v2.8.0-beta1/My-diary-2.8.0-beta1-fdroid.apk.sha256) · [Сообщить об ошибке](https://github.com/Ivein/My-diary/issues) · [Сборка из исходников](README.md#build-on-linux-x86_64) · [Лицензия](LICENSE)
