#!/usr/bin/env python3
"""Generate the list of node types the beCPG search indexer must not write.

The repository's BecpgSearchTrackingComponent never sent to Solr the nodes of a few data list item
types and of all their subtypes, except the types re-enabled by beCPG.solr.enableIndexForTypes. The
indexer has no data dictionary, so this script expands the subtypes from the content models of a
beCPG source tree and writes them, one prefixed QName per line, with the prefixes the indexer uses.

    ./generate-excluded-types.py --source ~/becpg-workspace/worktrees/26.3.0

Prefixes are resolved through the namespaces and imports of each model, then written with the
indexer prefix map (config/becpg-prefixes.json), so a model importing a namespace under another
prefix still produces the name the indexer compares.
"""

import argparse
import json
import os
import sys
import xml.etree.ElementTree as ElementTree

HERE = os.path.dirname(os.path.abspath(__file__))

# common-search-context.xml, property typesToExcludeFromSearch
DEFAULT_EXCLUDED_ROOTS = [
    "{http://www.bcpg.fr/model/becpg/1.0}productListItem",
    "{http://www.bcpg.fr/model/project/1.0}projectListItem",
    "{http://www.bcpg.fr/model/ecm/1.0}changeOrderListItem",
    "{http://www.bcpg.fr/model/publication/1.0}pubChannelList",
    "{http://www.bcpg.fr/model/quality/1.0}qualityListItem",
    "{http://www.bcpg.fr/model/survey/1.0}surveyList",
    "{http://www.bcpg.fr/model/becpg/1.0}regulatoryScoreList",
]

# becpg-config-plm.properties, beCPG.solr.enableIndexForTypes (exact types, not their subtypes)
DEFAULT_INCLUDED_TYPES = ["pjt:taskList", "pjt:deliverableList", "pjt:budgetList"]

SKIPPED_FOLDERS = {"target", "node_modules", ".git", "patches"}


def local_name(tag):
    """Return an XML tag without its namespace."""
    return tag.rsplit("}", 1)[-1]


def children(element, name):
    """Return the direct children of an element with a given local name."""
    return [child for child in element if local_name(child.tag) == name]


def model_files(source):
    """Yield the XML files of a source tree, skipping build output and tooling folders."""
    for folder, subfolders, files in os.walk(source):
        subfolders[:] = [sub for sub in subfolders if sub not in SKIPPED_FOLDERS]
        for name in files:
            if name.endswith(".xml"):
                yield os.path.join(folder, name)


def parse_model(path):
    """Return the root element when the file is a content model, else None."""
    try:
        root = ElementTree.parse(path).getroot()
    except ElementTree.ParseError:
        return None
    return root if local_name(root.tag) == "model" else None


def prefix_map(model):
    """Map the prefixes a model declares or imports to their namespace URIs."""
    prefixes = {}
    for section in ("imports", "namespaces"):
        for holder in children(model, section):
            for declaration in holder:
                if declaration.get("prefix") is not None and declaration.get("uri") is not None:
                    prefixes[declaration.get("prefix")] = declaration.get("uri")
    return prefixes


def to_clark(prefixed, prefixes, path):
    """Turn a prefixed QName of a model into {uri}local."""
    prefix, _, name = prefixed.partition(":")
    uri = prefixes.get(prefix)
    if uri is None:
        print("warning: unknown prefix '%s' in %s" % (prefix, path), file=sys.stderr)
        return None
    return "{%s}%s" % (uri, name)


def collect_parents(source):
    """Return {type: parent} for every type of every model of the source tree, as {uri}local."""
    parents = {}
    for path in model_files(source):
        model = parse_model(path)
        if model is None:
            continue
        prefixes = prefix_map(model)
        for types in children(model, "types"):
            for declaration in children(types, "type"):
                type_name = to_clark(declaration.get("name", ""), prefixes, path)
                parent_elements = children(declaration, "parent")
                if type_name is None or not parent_elements or not parent_elements[0].text:
                    continue
                parent = to_clark(parent_elements[0].text.strip(), prefixes, path)
                if parent is not None:
                    parents[type_name] = parent
    return parents


def subtypes_of(roots, parents):
    """Return the roots and every type that transitively extends one of them."""
    excluded = set(roots)
    for type_name in parents:
        ancestor = type_name
        seen = set()
        while ancestor is not None and ancestor not in seen:
            if ancestor in excluded:
                excluded.add(type_name)
                break
            seen.add(ancestor)
            ancestor = parents.get(ancestor)
    return excluded


def load_indexer_prefixes(path):
    """Read the indexer prefix map ({"prefixUriMap": {uri: prefix}})."""
    with open(path, encoding="utf-8") as handle:
        return json.load(handle)["prefixUriMap"]


def to_prefixed(clark, uri_to_prefix):
    """Turn {uri}local into the prefixed QName the indexer compares."""
    uri, name = clark[1:].split("}", 1)
    prefix = uri_to_prefix.get(uri)
    if prefix is None:
        print("warning: namespace %s missing from the indexer prefix map" % uri, file=sys.stderr)
        return None
    return "%s:%s" % (prefix, name)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", required=True, help="beCPG source tree holding the content models")
    parser.add_argument("--prefixes", default=os.path.join(HERE, "config", "becpg-prefixes.json"),
                        help="indexer prefix map (default: config/becpg-prefixes.json)")
    parser.add_argument("--output", default=os.path.join(HERE, "config", "becpg-excluded-types.txt"),
                        help="file to write (default: config/becpg-excluded-types.txt)")
    parser.add_argument("--exclude", action="append", help="excluded root as {uri}local (repeatable)")
    parser.add_argument("--include", action="append", help="type to keep indexing, prefixed (repeatable)")
    arguments = parser.parse_args()

    parents = collect_parents(os.path.expanduser(arguments.source))
    uri_to_prefix = load_indexer_prefixes(arguments.prefixes)
    excluded = subtypes_of(arguments.exclude or DEFAULT_EXCLUDED_ROOTS, parents)
    included = set(arguments.include or DEFAULT_INCLUDED_TYPES)
    prefixed = sorted({name for name in (to_prefixed(clark, uri_to_prefix) for clark in excluded)
                       if name is not None and name not in included})

    with open(arguments.output, "w", encoding="utf-8") as handle:
        handle.write("# Generated by generate-excluded-types.py from %d typed model declarations: do not edit.\n" % len(parents))
        handle.write("# Excluded roots and their subtypes, minus %s\n" % ", ".join(sorted(included)))
        for name in prefixed:
            handle.write(name + "\n")
    print("%d excluded types written to %s" % (len(prefixed), arguments.output))


if __name__ == "__main__":
    main()
