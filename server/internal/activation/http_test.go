package activation

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func TestActivationHTTPRejectsMalformedBodyAndWrongMethod(t *testing.T) {
	h := NewActivationHTTPHandler(nil, make([]byte, 32))
	bad := httptest.NewRecorder()
	h.ServeHTTP(bad, httptest.NewRequest(http.MethodPost, "/v1/device/challenges", strings.NewReader("{")))
	if bad.Code != http.StatusBadRequest {
		t.Fatalf("got %d", bad.Code)
	}
	wrong := httptest.NewRecorder()
	h.ServeHTTP(wrong, httptest.NewRequest(http.MethodGet, "/v1/device/challenges", nil))
	if wrong.Code != http.StatusMethodNotAllowed {
		t.Fatalf("got %d", wrong.Code)
	}
}

func TestActivationHTTPRateLimit(t *testing.T) {
	h := &activationHTTP{pepper: make([]byte, 32), limits: make(map[string]rateWindow), now: func() time.Time { return time.Unix(1000, 0) }}
	r := httptest.NewRequest(http.MethodPost, "/v1/device/challenges", strings.NewReader("{}"))
	r.RemoteAddr = "192.0.2.10:12345"
	for i := 0; i < 12; i++ {
		w := httptest.NewRecorder()
		if !h.allow(w, r) {
			t.Fatalf("limited too early at request %d", i+1)
		}
	}
	w := httptest.NewRecorder()
	if h.allow(w, r) {
		t.Fatal("expected rate limit on request 13")
	}
	if w.Code != http.StatusTooManyRequests {
		t.Fatalf("expected rate limit, got %d", w.Code)
	}
}

func TestActivationHTTPRateLimitWindowResets(t *testing.T) {
	now := time.Unix(2000, 0)
	h := &activationHTTP{limits: make(map[string]rateWindow), now: func() time.Time { return now }}
	r := httptest.NewRequest(http.MethodPost, "/v1/device/challenges", nil)
	r.RemoteAddr = "192.0.2.11:12345"
	for i := 0; i < 12; i++ {
		if !h.allow(httptest.NewRecorder(), r) {
			t.Fatalf("limited at request %d", i+1)
		}
	}
	if h.allow(httptest.NewRecorder(), r) {
		t.Fatal("expected request limit")
	}
	now = now.Add(time.Minute)
	if !h.allow(httptest.NewRecorder(), r) {
		t.Fatal("rate limit did not reset after one minute")
	}
}

func TestActivationHTTPRateLimitMapIsBoundedAndPrunesExpiredEntries(t *testing.T) {
	now := time.Unix(3000, 0)
	h := &activationHTTP{limits: make(map[string]rateWindow, maxRateLimitEntries), now: func() time.Time { return now }}
	for i := 0; i < maxRateLimitEntries; i++ {
		h.limits[fmt.Sprintf("192.0.2.%d", i)] = rateWindow{start: now, count: 1}
	}
	r := httptest.NewRequest(http.MethodPost, "/v1/device/challenges", nil)
	r.RemoteAddr = "198.51.100.1:12345"
	w := httptest.NewRecorder()
	if h.allow(w, r) {
		t.Fatal("expected full limiter to reject a new entry")
	}
	if w.Code != http.StatusTooManyRequests {
		t.Fatalf("expected 429, got %d", w.Code)
	}
	if len(h.limits) != maxRateLimitEntries {
		t.Fatalf("map grew beyond cap: %d", len(h.limits))
	}

	now = now.Add(time.Minute)
	if !h.allow(httptest.NewRecorder(), r) {
		t.Fatal("expired entries were not pruned")
	}
	if len(h.limits) != 1 {
		t.Fatalf("expected one live entry after pruning, got %d", len(h.limits))
	}
}
