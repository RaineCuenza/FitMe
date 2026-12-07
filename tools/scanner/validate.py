"""Evaluate the shipped model on Fashionpedia val2020. See MODEL.md for inputs."""
import argparse
from collections import defaultdict
from io import BytesIO
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np
from PIL import Image
from ai_edge_litert.interpreter import Interpreter

EDGE = 512
FLOOR = .45
GRID = (.65, .70, .75, .80, .85, .90, .93, .95, .97, .99)


def iou(a, b):
    w = max(0, min(a[2], b[2]) - max(a[0], b[0]))
    h = max(0, min(a[3], b[3]) - max(a[1], b[1]))
    intersection = w * h
    union = (a[2]-a[0]) * (a[3]-a[1]) + (b[2]-b[0]) * (b[3]-b[1]) - intersection
    return intersection / union if union > 0 else 0


def detect(model, im):
    w, h = im.size
    scale = EDGE / max(w, h)
    nw, nh = max(1, int(w*scale+.5)), max(1, int(h*scale+.5))
    left, top = (EDGE-nw)//2, (EDGE-nh)//2
    # Half-pixel bilinear sampling matches the Android filtered bitmap draw.
    rgb = im.convert("RGB").transform((nw, nh), Image.Transform.EXTENT, (0, 0, w, h),
                                      Image.Resampling.BILINEAR)
    canvas = Image.new("RGB", (EDGE, EDGE), (124, 116, 104))
    canvas.paste(rgb, (left, top))
    pixels = np.asarray(canvas, dtype=np.float32) / 255
    pixels = (pixels - np.float32([.485, .456, .406])) / np.float32([.229, .224, .225])
    model.set_tensor(model.get_input_details()[0]["index"], pixels[None])
    model.invoke()
    out = {t["name"]: model.get_tensor(t["index"])[0] for t in model.get_output_details()}
    p = np.exp(out["logits"] - out["logits"].max(-1, keepdims=True))
    p /= p.sum(-1, keepdims=True)
    labels = p.argmax(-1)
    kept = []
    for j in np.argsort(-p.max(-1)):
        label = int(labels[j])
        score = float(p[j, label])
        if score < FLOOR or label >= 27:
            continue
        x, y, bw, bh = out["boxes"][j] * EDGE
        box = np.clip([(x-bw/2-left)/nw, (y-bh/2-top)/nh, (x+bw/2-left)/nw, (y+bh/2-top)/nh], 0, 1).tolist()
        if box[2]-box[0] < .01 or box[3]-box[1] < .01:
            continue
        if any(k[0] == label and iou(k[2], box) >= .60 for k in kept):
            continue
        kept.append([label, score, box])
        if len(kept) == 20:
            break
    return kept


def measures(rows, label, threshold):
    tp = count = actual = 0
    for row in rows:
        targets = [g[1] for g in row["truth"] if g[0] == label]
        actual += len(targets)
        for lab, score, box in row["pred"]:
            if lab != label or score < threshold:
                continue
            count += 1
            matches = [iou(box, g) for g in targets]
            if matches and max(matches) >= .5:
                tp += 1
                targets.pop(matches.index(max(matches)))
    return {"predictions": count, "correct": tp, "actual": actual,
            "precision": tp/count if count else 0, "recall": tp/actual if actual else 0}


def report(rows):
    ordered = sorted(rows, key=lambda x: x["name"])
    calibration, held_out = ordered[::2], ordered[1::2]
    labels = {}
    for label in range(27):
        threshold = next((s for s in GRID if (m := measures(calibration, label, s))["predictions"] >= 20
                          and m["precision"] >= .85), None)
        result = measures(held_out, label, threshold if threshold is not None else FLOOR)
        automatic = threshold is not None and result["predictions"] >= 20 and result["precision"] >= .85
        review_floor = next((s for s in (.45, .55, *GRID) if (m := measures(calibration, label, s))["predictions"] >= 10
                             and m["precision"] >= .50), None)
        labels[label] = dict(threshold=threshold, automatic=automatic, review_floor=review_floor, **result)
    return {"calibration_images": len(calibration), "held_out_images": len(held_out), "labels": labels}


def main():
    parser = argparse.ArgumentParser()
    for arg in ("model", "annotations", "images", "cache", "report"):
        parser.add_argument("--"+arg, type=Path, required=True)
    args = parser.parse_args()
    annotations = json.loads(args.annotations.read_text())
    truth = defaultdict(list)
    for a in annotations["annotations"]:
        if a["category_id"] < 27 and not a.get("iscrowd"):
            truth[a["image_id"]].append(a)
    rows = [json.loads(x) for x in args.cache.read_text().splitlines()] if args.cache.exists() else []
    done = {row["name"] for row in rows}
    model = Interpreter(model_path=str(args.model), num_threads=2)
    model.allocate_tensors()
    with ZipFile(args.images) as images, args.cache.open("a", buffering=1) as cache:
        files = {Path(name).name: name for name in images.namelist()}
        for image in sorted(annotations["images"], key=lambda x: x["file_name"]):
            name = image["file_name"]
            if name in done:
                continue
            w, h = image["width"], image["height"]
            target = []
            for a in truth[image["id"]]:
                x, y, bw, bh = a["bbox"]
                target.append([a["category_id"], [x/w, y/h, (x+bw)/w, (y+bh)/h]])
            with Image.open(BytesIO(images.read(files[name]))) as im:
                pred = detect(model, im)
            row = {"name": name, "truth": target, "pred": pred}
            rows.append(row)
            cache.write(json.dumps(row)+"\n")
            if len(rows) % 100 == 0:
                print(f"Evaluated {len(rows)} images", flush=True)
    args.report.write_text(json.dumps(report(rows), indent=2)+"\n")


if __name__ == "__main__":
    main()
