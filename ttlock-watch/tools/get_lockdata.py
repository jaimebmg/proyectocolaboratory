#!/usr/bin/env python3
"""Obtiene el lockData de tus cerraduras desde la API en la nube de TTLock.

Uso (las credenciales van por variables de entorno, no por argumentos):
  export TT_CLIENT_ID=...  TT_CLIENT_SECRET=...  TT_USER=...  TT_PASS=...
  python3 tools/get_lockdata.py
Opcional: TT_HOST (por defecto https://euapi.ttlock.com; prueba https://api.ttlock.com si falla).
No subas la salida al repositorio: el lockData es un secreto.
"""
import hashlib, json, os, sys, time, urllib.parse, urllib.request

host = os.environ.get("TT_HOST", "https://euapi.ttlock.com")
cid, secret = os.environ["TT_CLIENT_ID"], os.environ["TT_CLIENT_SECRET"]

def call(method, path, params):
    data = urllib.parse.urlencode(params)
    if method == "POST":
        req = urllib.request.Request(host + path, data=data.encode())
    else:
        req = urllib.request.Request(f"{host}{path}?{data}")
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)

tok = call("POST", "/oauth2/token", {
    "clientId": cid, "clientSecret": secret,
    "username": os.environ["TT_USER"],
    "password": hashlib.md5(os.environ["TT_PASS"].encode()).hexdigest(),
})
if "access_token" not in tok:
    sys.exit(f"Error de token: {tok}")

lst = call("GET", "/v3/lock/list", {
    "clientId": cid, "accessToken": tok["access_token"],
    "pageNo": 1, "pageSize": 20, "date": int(time.time() * 1000),
})
for lock in lst.get("list", []):
    print("Nombre :", lock.get("lockAlias"))
    print("MAC    :", lock.get("lockMac"))
    print("lockData:", lock.get("lockData"))
    print()
if not lst.get("list"):
    print("Sin cerraduras:", lst)
