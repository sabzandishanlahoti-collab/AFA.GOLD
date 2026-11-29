package activation

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func TestActivationHTTPRejectsMalformedBodyAndWrongMethod(t *testing.T) {
	h:=NewActivationHTTPHandler(nil,make([]byte,32))
	bad:=httptest.NewRecorder()
	h.ServeHTTP(bad,httptest.NewRequest(http.MethodPost,"/v1/device/challenges",strings.NewReader("{")))
	if bad.Code!=http.StatusBadRequest { t.Fatalf("got %d",bad.Code) }
	wrong:=httptest.NewRecorder()
	h.ServeHTTP(wrong,httptest.NewRequest(http.MethodGet,"/v1/device/challenges",nil))
	if wrong.Code!=http.StatusMethodNotAllowed { t.Fatalf("got %d",wrong.Code) }
}

func TestActivationHTTPRateLimit(t *testing.T) {
	h:=&activationHTTP{pepper:make([]byte,32),limits:make(map[string]rateWindow),now:func()time.Time{return time.Unix(1000,0)}}
	r:=httptest.NewRequest(http.MethodPost,"/v1/device/challenges",strings.NewReader("{}"))
	r.RemoteAddr="192.0.2.10:12345"
	for i:=0;i<12;i++ {
		w:=httptest.NewRecorder()
		if !h.allow(w,r) { t.Fatalf("limited too early at request %d",i+1) }
	}
	w:=httptest.NewRecorder()
	if h.allow(w,r) { t.Fatal("expected rate limit on request 13") }
	if w.Code!=http.StatusTooManyRequests { t.Fatalf("expected rate limit, got %d",w.Code) }
}
