"""Private CPU inference service. Keep the model snapshot on a local read-only mount."""
import os

import torch
from fastapi import FastAPI
from pydantic import BaseModel, Field, StringConstraints
from typing import Annotated
from pyvi import ViTokenizer
from transformers import AutoModelForSequenceClassification, AutoTokenizer

version = os.environ["SENTIMENT_MODEL_VERSION"]
directory = os.environ["SENTIMENT_MODEL_DIR"]
tokenizer = AutoTokenizer.from_pretrained(directory, use_fast=False, local_files_only=True)
model = AutoModelForSequenceClassification.from_pretrained(
    directory, local_files_only=True, weights_only=True
).eval()
labels_by_index = ("NEG", "POS", "NEU")
if model.config.num_labels != len(labels_by_index):
    raise RuntimeError("The model must use the PhoBERT sentiment label order")
app = FastAPI(docs_url=None, redoc_url=None)
Text = Annotated[str, StringConstraints(max_length=2000)]

class Batch(BaseModel):
    texts: list[Text] = Field(min_length=1, max_length=32)

@app.get("/health")
def health():
    return {"version": version}

@app.post("/classify")
def classify(batch: Batch):
    segmented = [ViTokenizer.tokenize(text) for text in batch.texts]
    encoded = tokenizer(segmented, padding=True, truncation=True, max_length=256, return_tensors="pt")
    with torch.inference_mode():
        logits = model(**encoded).logits
    labels = [labels_by_index[index] for index in logits.argmax(-1).tolist()]
    return {"version": version, "labels": labels}
