"""Run after Maven verify to refresh the two frontend artifacts."""
import json
from pathlib import Path

docs = Path(__file__).resolve().parent
spec = json.loads((docs.parent / "target/openapi.json").read_text(encoding="utf8"))
(docs / "openapi.json").write_text(json.dumps(spec, ensure_ascii=False, indent=2) + "\n", encoding="utf8")
folders = {}
variables = {"baseUrl": "http://localhost:8080/api/v1", "accessToken": "", "refreshToken": "",
             "email": "organizer@example.invalid", "password": "", "id": "1", "memberId": "1"}


def example(schema, field=""):
    if "$ref" in schema:
        return example(spec["components"]["schemas"][schema["$ref"].split("/")[-1]], field)
    if "enum" in schema:
        return schema["enum"][0]
    if "properties" in schema:
        return {key: example(value, key) for key, value in schema["properties"].items()}
    if schema.get("type") in ("number", "integer"):
        return 1
    if schema.get("type") == "boolean":
        return False
    if field in variables:
        return "{{" + field + "}}"
    return {"starts": "2099-12-19T00:00:00Z", "ends": "2099-12-21T00:00:00Z",
            "deadline": "2099-12-18T00:00:00Z", "zone": "Europe/Chisinau",
            "availability": "sat morning", "displayName": "Alex Demo", "title": "Volunteer weekend",
            "checkIn": "2099-12-19T06:30:00Z", "checkOut": "2099-12-19T10:00:00Z"}.get(field, "Demo")


for path, methods in spec["paths"].items():
    for verb, op in methods.items():
        route = path.removeprefix("/api/v1").replace("{id}", "{{id}}").replace("{memberId}", "{{memberId}}")
        request = {"method": verb.upper(), "url": "{{baseUrl}}" + route, "header": []}
        if not op.get("security"):
            request["auth"] = {"type": "noauth"}
        content = op.get("requestBody", {}).get("content", {})
        if "multipart/form-data" in content:
            request["body"] = {"mode": "formdata", "formdata": [{"key": "file", "type": "file", "src": None}]}
        elif "application/json" in content:
            request["header"].append({"key": "Content-Type", "value": "application/json"})
            body = example(content["application/json"]["schema"])
            request["body"] = {"mode": "raw", "raw": json.dumps(body, ensure_ascii=False, indent=2)}
        item = {"name": verb.upper() + " " + route, "request": request}
        if route in ("/auth/login", "/auth/refresh"):
            item["event"] = [{"listen": "test", "script": {"type": "text/javascript", "exec": [
                "if (pm.response.code === 200) {", "  const t = pm.response.json().data;",
                "  pm.environment.set('accessToken', t.accessToken);",
                "  pm.environment.set('refreshToken', t.refreshToken);", "}"]}}]
        folders.setdefault(op["tags"][0], []).append(item)

collection = {"info": {"name": "VOLNET v1", "schema": "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
              "variable": [{"key": key, "value": value} for key, value in variables.items()],
              "auth": {"type": "bearer", "bearer": [{"key": "token", "value": "{{accessToken}}", "type": "string"}]},
              "item": [{"name": key, "item": value} for key, value in sorted(folders.items())]}
(docs / "postman").mkdir(exist_ok=True)
(docs / "postman/Volnet.postman_collection.json").write_text(
    json.dumps(collection, ensure_ascii=False, indent=2) + "\n", encoding="utf8")
print(sum(map(len, folders.values())), "operations")
