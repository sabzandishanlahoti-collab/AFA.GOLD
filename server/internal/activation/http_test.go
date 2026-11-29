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
	handler:=NewActivationHTTPHandler(nil,make([]byte,32))
	h,ok:=handler.(*activationHTTP)
	if !ok { t.Fatal("unexpected activation handler type") }
	h.now=func()time.Time{return time.Unix(1000,0)}
	for i:=0;i<12;i++ {
		w:=httptest.NewRecorder()
		h.ServeHTTP(w,httptest.NewRequest(http.MethodPost,"/v1/device/challenges",strings.NewReader("{}")))
		if w.Code==http.StatusTooManyRequests { t.Fatalf("limited too early at request %d",i+1) }
	}
	w:=httptest.NewRecorder()
	h.ServeHTTP(w,httptest.NewRequest(http.MethodPost,"/v1/device/challenges",strings.NewReader("{}")))
	if w.Code!=http.StatusTooManyRequests { t.Fatalf("expected rate limit, got %d",w.Code) }
}
