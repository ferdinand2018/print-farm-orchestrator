#!/usr/bin/env python3
"""Loopback-only print farm partner simulator. Requires Python 3.10+."""

import argparse
import json
import os
import re
import threading
import time
import xml.etree.ElementTree as ET
from collections import defaultdict
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit
from uuid import UUID

SOAP = "{http://schemas.xmlsoap.org/soap/envelope/}"
W = "{urn:printfarm:warehouse:v1}"
ET.register_namespace("s", SOAP[1:-1])
ET.register_namespace("w", W[1:-1])

lock = threading.Lock()
bookings = {}
stock = defaultdict(lambda: options.spool_grams)
printing = {}
printer_route = re.compile(r"(?:/printers/([a-zA-Z0-9_-]+))?/api/(job|files/local/([\w.-]+\.gcode))")


def reservation(operation, attempt, spool, grams):
    """All checks and changes run under the same lock, including deduplication."""
    item = bookings.get(attempt)
    if operation == "STATUS":
        return item or {"state": "UNKNOWN"}
    if operation == "RESERVE" and spool and grams > 0:
        if item:
            if item["spoolId"] != spool or item["reservedGrams"] != grams:
                return {"state": "CONFLICT"}
            return item
        enough = stock[spool] >= grams
        if enough:
            stock[spool] -= grams
        bookings[attempt] = {"state": "RESERVED" if enough else "DECLINED",
                             "spoolId": spool, "reservedGrams": grams}
        return bookings[attempt]
    if operation not in ("SETTLE", "RELEASE") or not item or item["state"] == "DECLINED":
        return {"state": "UNKNOWN"}
    if not (0 <= grams <= item["reservedGrams"]) or (operation == "RELEASE") != (grams == 0):
        return {"state": "CONFLICT"}
    if "usedGrams" in item:
        return item if item["usedGrams"] == grams else {"state": "CONFLICT"}
    stock[item["spoolId"]] += item["reservedGrams"] - grams
    item.update(state="SETTLED" if grams else "RELEASED", usedGrams=grams)
    return item


def soap_response(attempt, result):
    envelope = ET.Element(SOAP + "Envelope")
    body = ET.SubElement(envelope, SOAP + "Body")
    response = ET.SubElement(body, W + "ReservationResponse")
    for tag, value in {"attemptId": attempt, **result}.items():
        ET.SubElement(response, W + tag).text = str(value)
    return ET.tostring(envelope, encoding="utf-8", xml_declaration=True)


class Handler(BaseHTTPRequestHandler):
    def log_request(self, code="-", size="-"):
        self.log_message("%s %s", self.command, code)

    def reply(self, status, body=None):
        content_type = "text/xml" if isinstance(body, bytes) else "application/json"
        if body is None:
            body = b""
        elif not isinstance(body, bytes):
            body = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except (ConnectionResetError, BrokenPipeError):
            pass  # Intentional timeout after a committed reservation.

    def do_GET(self):
        url = urlsplit(self.path)
        if url.path == "/materials":
            code = parse_qs(url.query).get("code", [""])[0]
            if options.catalog_offline:
                return self.reply(503)
            return self.reply(200, {"code": code, "enabled": code.upper() in ("PLA", "PETG", "ABS", "TPU")})
        if url.path == "/demo":
            with lock:
                snapshot = {"stock": dict(stock), "printing": dict(printing),
                            "reservations": {k: v.copy() for k, v in bookings.items()}}
            return self.reply(200, snapshot)
        route = printer_route.fullmatch(url.path)
        if route and route[2] == "job":
            if self.headers.get("X-Api-Key") != options.api_key:
                return self.reply(403)
            with lock:
                current = printing.get(route[1] or "single")
            return self.reply(200, {"state": "Printing" if current else "Operational",
                                    "job": {"file": {"name": current}}})
        return self.reply(404)

    def do_POST(self):
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 <= size <= 32768:
                return self.reply(413)
            body = self.rfile.read(size)
            if self.path == "/ws":
                return self.warehouse(body)
            finish = re.fullmatch(r"/demo/finish/([a-zA-Z0-9_-]+)", self.path)
            if finish:
                with lock:
                    printing.pop(finish[1], None)
                return self.reply(204)
            route = printer_route.fullmatch(self.path)
            if route and route[3]:
                if self.headers.get("X-Api-Key") != options.api_key:
                    return self.reply(403)
                if json.loads(body) != {"command": "select", "print": True}:
                    return self.reply(400)
                printer = route[1] or "single"
                with lock:
                    busy = printer in printing
                    if not busy:
                        printing[printer] = route[3]
                return self.reply(409 if busy else 204)
            return self.reply(404)
        except (KeyError, ValueError, ET.ParseError):
            return self.reply(400)

    def warehouse(self, body):
        payload = ET.fromstring(body).find(SOAP + "Body/" + W + "ReservationRequest")
        if payload is None:
            return self.reply(400)
        fields = {child.tag.removeprefix(W): child.text for child in payload}
        attempt = str(UUID(fields["attemptId"]))
        operation = fields["operation"]
        with lock:
            result = reservation(operation, attempt, fields.get("spoolId"), int(fields.get("grams", 0)))
            response = soap_response(attempt, result)
            delayed = operation == "RESERVE" and options.lose_first_response
            if delayed:
                options.lose_first_response = False
        if delayed:
            time.sleep(5)
        return self.reply(200, response)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=9091)
    parser.add_argument("--spool-grams", type=int, default=1500)
    parser.add_argument("--lose-first-response", action="store_true")
    parser.add_argument("--catalog-offline", action="store_true")
    options = parser.parse_args()
    options.api_key = os.getenv("OCTOPRINT_API_KEY", "demo-only")
    with ThreadingHTTPServer(("127.0.0.1", options.port), Handler) as server:
        print(f"Partner simulator on http://127.0.0.1:{options.port}", flush=True)
        server.serve_forever()
