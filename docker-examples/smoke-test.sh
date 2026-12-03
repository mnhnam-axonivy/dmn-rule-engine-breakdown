#!/usr/bin/env bash
# Checks both engines with invoice-discount of the demo: a Gold customer gets 5 %.
#   JIT_URL=http://localhost:8090 DMN_URL=http://localhost:8091 docker-examples/smoke-test.sh
set -euo pipefail

JIT_URL="${JIT_URL:-http://localhost:8090}"
DMN_URL="${DMN_URL:-http://localhost:8091}"
MODEL="$(dirname "$0")/../rule-engine-demo/dmn/invoice-discount.dmn"
INPUT='{"invoice":{"customerTier":"Gold","orderAmount":1500,"lines":[{"product":"Monitor","category":"Accessories","quantity":1,"unitPrice":1500,"amount":1500}]}}'
EXPECTED='"discountPercent":5'
# on Windows, python3 may be the Store stub
for PYTHON in python3 python; do
  if "$PYTHON" -c "" > /dev/null 2>&1; then
    break
  fi
done

ready() {
  for _ in $(seq 1 60); do
    if curl -fs "$1/q/health/ready" > /dev/null; then
      return 0
    fi
    sleep 2
  done
  echo "Not ready: $1" >&2
  return 1
}

check() {
  if ! grep -q "$EXPECTED" <<< "$2"; then
    echo "$1 answered without $EXPECTED: $2" >&2
    exit 1
  fi
  echo "$1: ok"
}

ready "$JIT_URL"
ready "$DMN_URL"

# the JIT executor gets the DMN file with the call
jit_request="$("$PYTHON" -c 'import json, sys; print(json.dumps({"model": open(sys.argv[1], encoding="utf-8").read(), "context": json.loads(sys.argv[2])}))' "$MODEL" "$INPUT")"
check "JIT executor at $JIT_URL" "$(curl -fs -X POST -H 'Content-Type: application/json' --data-binary "$jit_request" "$JIT_URL/jitdmn/dmnresult")"

# the decision service gets the model name
check "DMN engine at $DMN_URL" "$(curl -fs -X POST -H 'Content-Type: application/json' --data-binary "$INPUT" "$DMN_URL/invoice-discount/dmnresult")"

# the probe of the connector's detection
probe='<definitions xmlns="https://www.omg.org/spec/DMN/20230324/MODEL/" id="_probe" name="probe" namespace="urn:probe"/>'
jit_status="$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/xml' --data-binary "$probe" "$JIT_URL/jitdmn/validate")"
dmn_status="$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/xml' --data-binary "$probe" "$DMN_URL/jitdmn/validate")"
if [ "$jit_status" != "200" ] || [ "$dmn_status" != "404" ]; then
  echo "/jitdmn/validate: the JIT executor answered $jit_status (expected 200), the DMN engine $dmn_status (expected 404)" >&2
  exit 1
fi
echo "/jitdmn/validate tells them apart: ok"
