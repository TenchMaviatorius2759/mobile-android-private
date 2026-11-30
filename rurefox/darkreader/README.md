# Dark Reader в Rufox

Режим «Тёмная везде» затемняет сайты без своей тёмной темы встроенным
[Dark Reader](https://github.com/darkreader/darkreader) (MIT, см.
`mobile/android/fenix/app/src/main/assets/extensions/darkreader/LICENSE`).
Собранное расширение лежит в `assets/extensions/darkreader/`, патч и сборка — здесь.

Что меняет `rufox.patch`:

- нет вкладки справки при установке и адреса при удалении;
- новости с darkreader.org не загружаются, синхронизация настроек выключена;
- `rufox-bridge.ts`: настройки приходят из приложения по native messaging
  (`connectNative("rufox")`), принимается только список исключений.

При сборке из манифеста убираются попап, команды и разрешения
`contextMenus` и `theme`, добавляется `nativeMessaging`, id меняется на
`darkreader@rufox`. Интерфейс самого Dark Reader в APK не попадает:
режим и исключения настраиваются в «Настройки → Тёмная тема сайтов».

Обновление на новую версию:

```sh
rurefox/darkreader/build.sh v4.9.136
```

Если патч не применился, его нужно поправить под новую версию и
пересобрать.
