"""Inventory REST credential validation. Never print credential values."""
import re

RECIPIENTS = {
    "INVENTORY_AUTHZ_KEY": frozenset(("member", "inventory")),
    "WORKORDER_AUTHZ_KEY": frozenset(("member", "workorder")),
    "INVENTORY_WORKORDER_SERVICE_KEY": frozenset(("inventory", "workorder")),
}
MANAGED = {
    **RECIPIENTS,
    "ASSET_AUTHZ_KEY": frozenset(("member", "asset")),
    "AI_AUTHZ_KEY": frozenset(("member", "ai")),
    "ASSET_PROVISION_KEY": frozenset(("member", "asset")),
    "MEMBER_UNIT_INTERNAL_KEY": frozenset(("member", "asset")),
    "WORKORDER_GRPC_SERVICE_KEY": frozenset(("workorder", "mcp")),
}

def validate(values, required=RECIPIENTS):
    errors = []
    seen = {}
    for key in MANAGED:
        value = values.get(key, "")
        if not value:
            if key in required:
                errors.append(key + ": missing")
            continue
        if key in required and (len(value) < 43 or value.startswith("REPLACE_")
                                or not re.fullmatch(r"[A-Za-z0-9_+/=-]+", value)):
            errors.append(key + ": invalid credential format (minimum 43 characters)")
        if value in seen and (key in RECIPIENTS or seen[value] in RECIPIENTS):
            errors.append(key + ": duplicates " + seen[value])
        if value not in seen or key in RECIPIENTS:
            seen[value] = key
    return errors

def scoped_environment(parent, service, values):
    env = {k:v for k,v in parent.items() if k.upper() not in MANAGED}
    for key, recipients in MANAGED.items():
        if service in recipients:
            env[key] = values.get(key, "")
    return env

def compose_mapping_errors(source):
    # Contract checker for the canonical mapping-style compose.yml.
    service = None
    in_services = False
    found = {key: set() for key in RECIPIENTS}
    errors = []
    for line in source.splitlines():
        if re.match(r"^\S", line):
            in_services = line.strip() == "services:"
            service = None
        if not in_services:
            continue
        match = re.match(r"^  ([\w-]+):\s*$", line)
        if match:
            service = match.group(1)
        for key in RECIPIENTS:
            if re.match(r"^\s+"+key+r"\s*:",line):
                found[key].add(service)
                if not re.search(r"\$\{"+key+r"(?::[-?][^}]*)?\}",line):
                    errors.append(key+": incorrect Compose source")
    for key, expected in RECIPIENTS.items():
        if found[key] != expected:
            errors.append(key+": unexpected Compose recipients")
    return errors
