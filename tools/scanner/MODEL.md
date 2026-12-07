# FITME on-device clothing recognition

FITME bundles a fixed-size LiteRT export of valentinafevu’s Fashionpedia YOLOS detector. YOLOS produces a set of garment proposals from one photograph. Independent boxes allow FITME to show a jacket, trousers and shoes together. The fine-tune is published under MIT and the YOLOS-Small base under Apache 2.0. Both notices ship in the APK. [Fine-tuned weights and model card](https://huggingface.co/valentinafevu/yolos-fashionpedia/tree/0cfdb77c01cfbf0838b940ecff9c572f84c9d4f4) · [Base model](https://huggingface.co/hustvl/yolos-small)

| Artifact | Identity |
| --- | --- |
| Source | `valentinafevu/yolos-fashionpedia`, revision `0cfdb77c01cfbf0838b940ecff9c572f84c9d4f4` |
| Source `pytorch_model.bin` SHA-256 | `1b5f4cc272f8f32b2f25b129f9ce7df4756cb030d5fbd234c790b6a9eef962a1` |
| Shipped `app/src/main/assets/fashion/yolos-512.tflite` | 57,135,744 bytes, SHA-256 `bb9cb7af17eef6bad2949dca400949f6e961f052ca903e9153e09842a05fce8c` |
| Android inference | `com.google.ai.edge.litert:litert:1.4.2`, CPU interpreter, two threads |
| Input | One float32 RGB tensor, NHWC `[1,512,512,3]` |
| Outputs | Float32 `logits[1,100,47]` and `boxes[1,100,4]` in center-x, center-y, width, height order |

The image processor applies EXIF rotation and reflection, then strips metadata. The detector rescales the upright photo bilinearly, preserving its aspect ratio, rounds the scaled dimensions and centers them in 512 × 512 pixels. Padding uses RGB (124, 116, 104). Channels are divided by 255, centered by (0.485, 0.456, 0.406) and divided by (0.229, 0.224, 0.225). The Android adapter checks the tensor types and shapes and looks up both outputs by name. It removes letterbox padding when mapping boxes back onto the photo.

There are 46 Fashionpedia classes plus a no-object logit. FITME applies a softmax across all 47 classes, discards parts and background, and suppresses duplicate proposals of the same type at box IoU ≥ 0.60. Different overlapping types can survive. At most 20 proposals enter review. Dominant color comes from the interior of a box, excluding other detected boxes. It requires at least 60 samples and a 55% majority. Low light, overexposure and low detail trigger review and withhold color. Materials, brand, pattern and style have no image prediction in this version.

## Accuracy and display policy

The published Fashionpedia validation set has 1,158 annotated images. Sorting by filename and taking alternating images gives 579 calibration and 579 held-out examples. The evaluator uses one-to-one, same-class matches at IoU ≥ 0.50. An automatic label needs at least 20 predictions and 85% precision on each split at the calibration threshold. Review candidates need ten calibration predictions and 50% precision at their review threshold. These figures measure detection against Fashionpedia annotations. The confidence shown in the app is a model score.

| Display in FITME | Model score required |
| --- | --- |
| Dress, accepted automatically on a clear photo | ≥ 0.90 |
| Top, jacket, trousers, shorts, skirt, coat or dress to review | ≥ 0.45 |
| Glasses or hat to review | ≥ 0.55 |
| Tights or stockings, bag or wallet to review | ≥ 0.65 |
| Shoe to review | ≥ 0.70 |

At 0.90 the dress detector matched 120 of 141 proposed dresses on the held-out split (85.1% precision), covering 120 of 254 annotated dresses (47.2% recall). Every other displayed model label needs confirmation before styling or shopping. A user can add missed pieces or choose a more specific type such as hoodie, jeans or sneakers. The 512-pixel input limits small and occluded items. [Per-class validation results](fashionpedia-validation.json) · [Dataset and annotations](https://github.com/cvdfoundation/fashionpedia)

## Rebuild or audit the asset

The Android build reads the committed export. It needs no Python environment or model download. To audit it, run `shasum -a 256 app/src/main/assets/fashion/yolos-512.tflite`.

For a new export, use the pinned checkpoint in an isolated Python environment. The conversion tool versions used for the bundled model were PyTorch 2.8.0, torchvision 0.23.0, Transformers 4.56.2, ONNX 1.19.1, onnx2tf 2.6.9 and AI Edge Quantizer 0.10.1.

1. Load `YolosForObjectDetection.from_pretrained` with the repository and revision above, `attn_implementation="eager"`, and call `eval()`. Wrap the forward pass to return only `outputs.logits` and `outputs.pred_boxes`.
2. Export with `torch.onnx.export`, a zero input of shape `(1,3,512,512)`, `opset_version=17`, `dynamo=False`, input name `pixels` and output names `logits` and `boxes`. Keep the graph static.
3. Convert to a float32 NHWC LiteRT model with onnx2tf. Disable ONNX simplification with `-nuo` and preserve tensor names with `-coion`. Use the float32 conversion as the quantizer input. [onnx2tf](https://github.com/PINTO0309/onnx2tf/tree/2.6.9)
4. Create `quantizer.Quantizer(float32_path)` from `ai_edge_quantizer`. Apply `load_quantization_recipe(recipe.weight_only_wi8_afp32())`, then `quantize().export_model(output_path)`. Weights use reduced storage while inputs, activations and outputs remain float32. [AI Edge Quantizer](https://github.com/google-ai-edge/ai-edge-quantizer)
5. Inspect the output tensors and rerun validation for any new binary. Use a fresh predictions file for each model or dataset. From the project root, after downloading the official validation ZIP and instance annotations, run the following with `ai-edge-litert==2.4.1`, NumPy and Pillow installed.

```sh
python tools/scanner/validate.py \
  --model app/src/main/assets/fashion/yolos-512.tflite \
  --annotations instances_attributes_val2020.json \
  --images val_test2020.zip \
  --cache predictions.jsonl \
  --report validation.json
```

## Test photographs and attribution

The instrumented test APK contains three unmodified photos from the published Fashionpedia validation archive. The main app contains the detector and catalog artwork only. The source annotations identify the image hosts and licenses below. They give no individual photographer names for these records. Fashionpedia's ontology and annotations are credited to the Fashionpedia Consortium under CC BY 4.0. [Dataset terms](https://fashionpedia.github.io/home/data_license.html) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)

| Test file | Original archive filename | Image license |
| --- | --- | --- |
| `casual.jpg` | `458aec6dd827b8585dbfeeb7bd4cf4c9.jpg` | [Unsplash, id 7](https://unsplash.com/license) |
| `dress.jpg` | `2f7129e13432dae85d1378fffaae0a75.jpg` | [Unsplash, id 7](https://unsplash.com/license) |
| `layers.jpg` | `c20cd495aea72107c49299e4f957ef2b.jpg` | [Pexels, id 8](https://www.pexels.com/license/) |
