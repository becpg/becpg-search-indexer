#!/usr/bin/env python3
"""Adds the phrase (quote) analyzers to an existing Alfresco content index (#35261).

    ./add-quote-analyzers.py http://localhost:9200 becpg [--apply]

The index-time word_delimiter_graph keeps the original word and its parts (OpenSearch -> opensearch, open, search),
so a phrase whose analysis yields alternatives of different lengths fails in Lucene span queries ("Recette
OpenSearch 1797367397" found nothing). The beCPG repository defines locale_text_quote and locale_cross_text_quote
(same as the query analyzers, without preserve_original nor catenation) and Alfresco maps them as
search_quote_analyzer on the fields it creates; this script does the same on an index created before:
closes the index, adds the filter and analyzers, reopens it and sets search_quote_analyzer on every text field
whose search analyzer is locale_text_query or locale_cross_text_query. No reindex: only the query side changes.
Dry run by default.
"""
import json
import sys
import urllib.request

QUOTE_FILTER = "custom_word_delimiter_graph_quote"
QUOTE_FILTER_DEFINITION = {"type": "word_delimiter_graph", "generate_word_parts": True, "generate_number_parts": True,
                           "split_on_case_change": True, "split_on_numeric": True, "stem_english_possessive": True}
QUOTE_OF = {"locale_text_query": "locale_text_quote", "locale_cross_text_query": "locale_cross_text_quote"}


def call(method, url, body=None):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    request = urllib.request.Request(url, data=data, method=method, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=300) as response:
        return json.load(response)


def quote_analyzers(analysis):
    added = {}
    for query_name, quote_name in QUOTE_OF.items():
        query = analysis.get("analyzer", {}).get(query_name)
        if query and quote_name not in analysis["analyzer"]:
            added[quote_name] = dict(query, filter=[QUOTE_FILTER if f == "custom_word_delimiter_graph" else f
                                                    for f in query.get("filter", [])])
    return added


def full_definition(field):
    """The whole field definition: copy_to and meta are updatable, so a mapping update that omits them drops them."""
    return {key: value for key, value in field.items() if key not in ("fields", "properties")}


def quoted_properties(properties):
    """The properties (and sub-fields) to update, each with its complete definition plus the quote analyzer."""
    update = {}
    for name, field in properties.items():
        changed = {}
        quote = QUOTE_OF.get(field.get("search_analyzer"))
        if quote and field.get("search_quote_analyzer") != quote:
            changed = full_definition(field)
            changed["search_quote_analyzer"] = quote
        sub_fields = quoted_properties(field.get("fields", {}))
        if sub_fields:
            changed = changed or full_definition(field)
            changed["fields"] = sub_fields
        nested = quoted_properties(field.get("properties", {}))
        if nested:
            changed = {"type": field["type"]} if "type" in field else {}
            changed["properties"] = nested
        if changed:
            update[name] = changed
    return update


def main(base, index, apply):
    settings = call("GET", f"{base}/{index}/_settings")
    analysis = next(iter(settings.values()))["settings"]["index"]["analysis"]
    analyzers = quote_analyzers(analysis)
    mapping = next(iter(call("GET", f"{base}/{index}/_mapping").values()))["mappings"]
    properties = quoted_properties(mapping.get("properties", {}))
    print(f"analyzers to add: {sorted(analyzers)}; fields to update: {len(properties)}")
    if not apply:
        print("dry run: add --apply")
        return 0
    if analyzers:
        call("POST", f"{base}/{index}/_close")
        try:
            call("PUT", f"{base}/{index}/_settings",
                 {"analysis": {"filter": {QUOTE_FILTER: QUOTE_FILTER_DEFINITION}, "analyzer": analyzers}})
        finally:
            call("POST", f"{base}/{index}/_open")
    if properties:
        call("PUT", f"{base}/{index}/_mapping", {"properties": properties})
    print("done")
    return 0


if __name__ == "__main__":
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1].rstrip("/"), sys.argv[2], "--apply" in sys.argv))
