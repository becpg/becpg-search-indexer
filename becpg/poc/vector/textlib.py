"""Consolidated texts of the vector search POC.

base: the L7 contract of the indexer (EmbeddingTextBuilder, default becpg.embedding.text-fields): one line per property.
rich: the same lines plus the labels of the associations and data list rows (hierarchy, ingredients with their
      technological function, claims, suppliers, origins), read from the target documents of the same index.
"""
ENC = lambda q: q.replace(":", "%3A")
BASE_FIELDS = ["cm:name", "cm:title", "bcpg:legalName", "bcpg:pluralLegalName", "bcpg:code", "bcpg:erpCode",
               "cm:description", "bcpg:productComments"]
LABEL_FIELDS = [ENC(f) for f in ("bcpg:legalName", "bcpg:charactName", "bcpg:lkvValue", "bcpg:lvValue", "cm:title", "cm:name")]
# association (single or multiple) -> line label
ASSOCS = {"bcpg:productHierarchy1": "family", "bcpg:productHierarchy2": "subfamily", "bcpg:suppliers": "suppliers",
          "bcpg:geoOrigin": "origin", "bcpg:ingTypeV2": "function"}
MAX_INGREDIENTS = 15
MAX_LENGTH = 4000


def as_list(value):
    if value is None:
        return []
    return value if isinstance(value, list) else [value]


def node_id(ref):
    return ref.rsplit("/", 1)[-1] if isinstance(ref, str) else None


def strings(value):
    return [v.strip() for v in as_list(value) if isinstance(v, str) and v.strip()]


def base_text(src):
    lines = []
    for field in BASE_FIELDS:
        values = strings(src.get(ENC(field)))
        if values:
            lines.append(f"{field.split(':')[1]}: {', '.join(values)}")
    return "\n".join(lines)[:MAX_LENGTH]


def references(src):
    """Node ids whose label the rich text needs (first hop)."""
    ids = set()
    for assoc in ASSOCS:
        ids.update(filter(None, map(node_id, as_list(src.get(ENC(assoc))))))
    for row in as_list(src.get("dl_ingList")):
        ids.add(node_id(row.get(ENC("bcpg:ingListIng"))))
    for row in as_list(src.get("dl_labelClaimList")):
        if row.get(ENC("bcpg:lclClaimValue")) == "true":
            ids.add(node_id(row.get(ENC("bcpg:lclLabelClaim"))))
    ids.discard(None)
    return ids


def label(doc):
    if not doc:
        return None
    for field in LABEL_FIELDS:
        values = strings(doc.get(field))
        if values:
            return values[0]
    return None


def rich_text(src, targets):
    """targets: node id -> source of the target document (ingredients carry their own resolved function label)."""
    lines = [base_text(src)] if base_text(src) else []
    for assoc, name in ASSOCS.items():
        labels = [label(targets.get(i)) for i in map(node_id, as_list(src.get(ENC(assoc))))]
        labels = [l for l in labels if l]
        if labels:
            lines.append(f"{name}: {', '.join(dict.fromkeys(labels))}")
    rows = sorted(as_list(src.get("dl_ingList")), key=lambda r: -(r.get(ENC("bcpg:ingListQtyPerc")) or 0))
    ingredients, functions = [], []
    for row in rows[:MAX_INGREDIENTS]:
        ing = targets.get(node_id(row.get(ENC("bcpg:ingListIng"))))
        name = label(ing)
        if not name:
            continue
        function = ing.get("_function")
        ingredients.append(f"{name} ({function})" if function else name)
        if function:
            functions.append(function)
        description = strings(ing.get(ENC("cm:description")))
        if description and description[0].lower() != name.lower():
            ingredients[-1] += f" - {description[0][:160]}"
    if ingredients:
        lines.append("ingredients: " + "; ".join(ingredients))
    if functions:
        lines.append("ingredient functions: " + ", ".join(dict.fromkeys(functions)))
    claims = [label(targets.get(node_id(r.get(ENC("bcpg:lclLabelClaim"))))) for r in as_list(src.get("dl_labelClaimList"))
              if r.get(ENC("bcpg:lclClaimValue")) == "true"]
    claims = [c for c in claims if c]
    if claims:
        lines.append("claims: " + ", ".join(dict.fromkeys(claims)))
    return "\n".join(lines)[:MAX_LENGTH]
