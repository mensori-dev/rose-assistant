"""Нарезка листа Rose на картинки для приложения.

Запуск: py art/crop_rose.py
Исходник: art/rose-sheet.jpg
Куда: app/src/main/res/drawable-nodpi/*.webp
"""

import os

from PIL import Image, ImageOps

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC_PATH = os.path.join(ROOT, "art", "rose-sheet.jpg")
OUT_DIR = os.path.join(ROOT, "app", "src", "main", "res", "drawable-nodpi")

# имя, рамка (left, top, right, bottom), размер квадрата
CROPS = [
    ("rose_face_neutral", (6, 895, 246, 1145), 320),
    ("rose_face_sleepy", (257, 895, 497, 1145), 320),
    ("rose_face_happy", (520, 895, 742, 1145), 320),
    ("rose_face_angry", (770, 895, 992, 1145), 320),
    ("rose_face_sad", (1015, 895, 1245, 1145), 320),
    ("rose_face_portrait", (70, 70, 550, 550), 512),
    ("rose_face_profile", (720, 470, 940, 690), 320),
    ("rose_eye", (1070, 30, 1235, 185), 256),
    ("rose_icon_rose", (1050, 480, 1240, 700), 256),
    ("rose_icon_cross", (1080, 330, 1230, 500), 256),
]


def main() -> None:
    source = Image.open(SRC_PATH).convert("RGB")
    os.makedirs(OUT_DIR, exist_ok=True)
    for name, box, size in CROPS:
        image = ImageOps.fit(
            source.crop(box),
            (size, size),
            method=Image.Resampling.LANCZOS,
        )
        path = os.path.join(OUT_DIR, name + ".webp")
        image.save(path, "WEBP", quality=92, method=6)
        print(name, image.size)


if __name__ == "__main__":
    main()
