#!/usr/bin/env python3
"""Generate the data list fields the beCPG search indexer nests on their entity document.

Each data list type listed here becomes, on the entity document, a nested field named
dl_<localName of the list item type>, one element per line. An element carries LINE_ID (the node
reference of the line, added by the indexer, never listed here), the properties and the peer associations of the line: those of the list item type, of its parent types up to (excluded)
bcpg:entityListItem's own parents, and of their mandatory aspects. The indexer has no data dictionary, so
this script reads the content models of a beCPG source tree and writes one line per field:

    <list item type> <field> <kind>

with kind one of assoc, noderef, text, mltext, keyword, long, double, boolean, date.

    ./generate-datalist-fields.py --source ~/becpg-workspace/worktrees/26.3.0

Prefixes are written with the indexer prefix map (config/becpg-prefixes.json), as for
generate-excluded-types.py, whose model helpers this script reuses.
"""

import argparse
import importlib.util
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))

BECPG = "{http://www.bcpg.fr/model/becpg/1.0}"
DEFAULT_LIST_TYPES = [
    BECPG + "ingList",
    BECPG + "allergenList",
    BECPG + "nutList",
    BECPG + "costList",
    BECPG + "physicoChemList",
    BECPG + "microbioList",
    BECPG + "lcaList",
    BECPG + "labelClaimList",
    BECPG + "svhcList",
    "{http://www.bcpg.fr/model/pack/1.0}labelingList",
    BECPG + "packagingList",
    BECPG + "compoList",
    "{http://www.bcpg.fr/model/mpm/1.0}processList",
    "{http://www.bcpg.fr/model/survey/1.0}surveyList",
    "{http://www.bcpg.fr/model/pack/1.0}packagingComponentList",
    BECPG + "regulatoryScoreList",
]

# Classes whose properties are never copied into a line: the content and object roots.
STOP_CLASSES = {
    "{http://www.alfresco.org/model/content/1.0}content",
    "{http://www.alfresco.org/model/content/1.0}cmobject",
    "{http://www.alfresco.org/model/system/1.0}base",
}

KINDS = {
    "d:text": "text",
    "d:mltext": "mltext",
    "d:int": "long",
    "d:long": "long",
    "d:float": "double",
    "d:double": "double",
    "d:boolean": "boolean",
    "d:date": "date",
    "d:datetime": "date",
    "d:noderef": "noderef",
    "d:category": "noderef",
    "d:qname": "keyword",
    "d:locale": "keyword",
}


def load_helpers():
    """Import generate-excluded-types.py, whose file name is not a module name."""
    spec = importlib.util.spec_from_file_location("generate_excluded_types",
                                                  os.path.join(HERE, "generate-excluded-types.py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class ModelClass:
    """The union of every declaration of one type or aspect found in the source tree."""

    def __init__(self):
        self.parent = None
        self.aspects = []
        self.properties = {}
        self.associations = []


def read_class(helpers, declaration, prefixes, path, model_class):
    """Merge one type or aspect declaration into its ModelClass."""
    parents = helpers.children(declaration, "parent")
    if parents and parents[0].text:
        model_class.parent = helpers.to_clark(parents[0].text.strip(), prefixes, path)
    for holder in helpers.children(declaration, "mandatory-aspects"):
        for aspect in holder:
            clark = helpers.to_clark((aspect.text or "").strip(), prefixes, path)
            if clark is not None and clark not in model_class.aspects:
                model_class.aspects.append(clark)
    for holder in helpers.children(declaration, "properties"):
        for prop in helpers.children(holder, "property"):
            types = helpers.children(prop, "type")
            name = helpers.to_clark(prop.get("name", ""), prefixes, path)
            if name is not None and types and types[0].text:
                model_class.properties[name] = types[0].text.strip()
    for holder in helpers.children(declaration, "associations"):
        for association in helpers.children(holder, "association"):
            name = helpers.to_clark(association.get("name", ""), prefixes, path)
            if name is not None and name not in model_class.associations:
                model_class.associations.append(name)


def collect_classes(helpers, source):
    """Return {class: ModelClass} for every type and aspect of the source tree, as {uri}local."""
    classes = {}
    for path in helpers.model_files(source):
        model = helpers.parse_model(path)
        if model is None:
            continue
        prefixes = helpers.prefix_map(model)
        for section, tag in (("types", "type"), ("aspects", "aspect")):
            for holder in helpers.children(model, section):
                for declaration in helpers.children(holder, tag):
                    name = helpers.to_clark(declaration.get("name", ""), prefixes, path)
                    if name is not None:
                        read_class(helpers, declaration, prefixes, path, classes.setdefault(name, ModelClass()))
    return classes


def class_closure(list_type, classes):
    """Return the list type, its parents up to the stop classes and all their mandatory aspects, in order."""
    ordered = []
    pending = [list_type]
    while pending:
        name = pending.pop(0)
        if name in STOP_CLASSES or name in ordered or name not in classes:
            continue
        ordered.append(name)
        model_class = classes[name]
        pending.extend(model_class.aspects)
        if model_class.parent is not None:
            pending.append(model_class.parent)
    return ordered


def fields_of(list_type, classes):
    """Return [(field, kind)] of a list type, as {uri}local, properties of unsupported types skipped."""
    fields = {}
    for name in class_closure(list_type, classes):
        model_class = classes[name]
        for prop, data_type in model_class.properties.items():
            kind = KINDS.get(data_type)
            if kind is not None:
                fields.setdefault(prop, kind)
        for association in model_class.associations:
            fields.setdefault(association, "assoc")
    return sorted(fields.items())


def main():
    helpers = load_helpers()
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", required=True, action="append",
                        help="source tree holding the content models (repeatable, e.g. a client model)")
    parser.add_argument("--prefixes", default=os.path.join(HERE, "config", "becpg-prefixes.json"),
                        help="indexer prefix map (default: config/becpg-prefixes.json)")
    parser.add_argument("--output", default=os.path.join(HERE, "config", "becpg-datalist-fields.txt"),
                        help="file to write (default: config/becpg-datalist-fields.txt)")
    parser.add_argument("--list-type", action="append", help="list item type as {uri}local (repeatable)")
    arguments = parser.parse_args()

    classes = {}
    for source in arguments.source:
        classes.update(collect_classes(helpers, os.path.expanduser(source)))
    uri_to_prefix = helpers.load_indexer_prefixes(arguments.prefixes)
    lines = []
    for list_type in arguments.list_type or DEFAULT_LIST_TYPES:
        prefixed_type = helpers.to_prefixed(list_type, uri_to_prefix)
        if list_type not in classes or prefixed_type is None:
            print("warning: list type %s not found in the models" % list_type, file=sys.stderr)
            continue
        for field, kind in fields_of(list_type, classes):
            prefixed_field = helpers.to_prefixed(field, uri_to_prefix)
            if prefixed_field is not None:
                lines.append("%s %s %s" % (prefixed_type, prefixed_field, kind))

    with open(arguments.output, "w", encoding="utf-8") as handle:
        handle.write("# Generated by generate-datalist-fields.py from %d model classes: do not edit.\n" % len(classes))
        handle.write("# <list item type> <field> <kind>; kinds: assoc noderef text mltext keyword long double boolean date\n")
        for line in lines:
            handle.write(line + "\n")
    print("%d data list fields written to %s" % (len(lines), arguments.output))


if __name__ == "__main__":
    main()
