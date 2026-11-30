# Иконка и логотип Rufox

`gerb.png` — цифровой силуэт герба России (чёрный с прозрачностью). Из него
собираются все ресурсы в `mobile/android/fenix/app/src/release/res`:

- `make_icon.py` — векторизует герб (potrace) и делает адаптивную иконку
  (`drawable/ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`), фон
  `#C8102E` и растровые `mipmap-*/ic_launcher*.webp`;
- `make_wordmarks.py` — логотип и надпись «Rufox» на главном экране и в
  превью виджета, в тех же размерах, что ресурсы Firefox.

```sh
pip install potracer pillow numpy
python3 rurefox/branding/make_icon.py rurefox/branding/gerb.png /tmp/rufox-icon
python3 rurefox/branding/make_wordmarks.py rurefox/branding/gerb.png \
  mobile/android/fenix/app/src/release/res   # перезаписывает файлы на месте
```

`make_wordmarks.py` берёт размеры из текущих файлов, поэтому запускать его
нужно на оригинальных ресурсах Firefox (после обновления версии).
