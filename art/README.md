# Лицо Rose

`rose-sheet.jpg` — исходный лист. `crop_rose.py` режет его на картинки для
приложения и кладёт их в `app/src/main/res/drawable-nodpi/`.

Что куда:

- `rose_face_portrait` — крупный портрет, шапка чата и виджет;
- `rose_face_neutral`, `sleepy`, `happy`, `angry`, `sad` — эмоции;
- `rose_face_profile` — «думает»;
- `rose_eye` — «слушает»;
- `rose_icon_rose`, `rose_icon_cross` — мелочи интерфейса.

Пересобрать после замены листа:

```powershell
py art\crop_rose.py
```

Скрипт только режет и сжимает, исходник не меняет.
