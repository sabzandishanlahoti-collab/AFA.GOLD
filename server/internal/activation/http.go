package activation

import (
	"crypto/rand"
	"database/sql"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

const (
	maxActivationRequestBytes = 4096
	maxRateLimitEntries = 10000
)

type activationHTTP struct {
	db *sql.DB
	pepper []byte
	mu sync.Mutex
	limits map[string]rateWindow
	now func() time.Time
}
type rateWindow struct { start time.Time; count int }
type challengeRequest struct { ActivationCode string `json:"activation_code"`; PublicKey string `json:"public_key"` }
type claimRequest struct { ActivationCode string `json:"activation_code"`; ChallengeID string `json:"challenge_id"`; Nonce string `json:"nonce"`; PublicKey string `json:"public_key"`; Signature string `json:"signature"` }
type challengeResponse struct { ChallengeID string `json:"challenge_id"`; Nonce string `json:"nonce"`; ExpiresAt time.Time `json:"expires_at"` }
type claimResponse struct { RefreshToken string `json:"refresh_token"`; RefreshExpiresAt time.Time `json:"refresh_expires_at"`; SubscriptionStatus string `json:"subscription_status"` }

// NewActivationHTTPHandler exposes first-claim endpoints. Deploy behind TLS
// and a distributed edge rate limiter; the in-process limiter is per instance.
func NewActivationHTTPHandler(db *sql.DB, pepper []byte) http.Handler {
	h := &activationHTTP{db:db, pepper:append([]byte(nil),pepper...), limits:make(map[string]rateWindow), now:time.Now}
	mux:=http.NewServeMux()
	mux.HandleFunc("POST /v1/device/challenges",h.createChallenge)
	mux.HandleFunc("POST /v1/subscriptions/claim",h.claim)
	return securityHeaders(mux)
}
func securityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){
		w.Header().Set("Cache-Control","no-store")
		w.Header().Set("X-Content-Type-Options","nosniff")
		w.Header().Set("Referrer-Policy","no-referrer")
		next.ServeHTTP(w,r)
	})
}
func (h *activationHTTP) allow(w http.ResponseWriter,r *http.Request) bool {
	ip:=clientIP(r.RemoteAddr); now:=h.now()
	h.mu.Lock(); defer h.mu.Unlock()
	window,ok:=h.limits[ip]
	if !ok {
		if len(h.limits) >= maxRateLimitEntries {
			for key, value := range h.limits {
				if now.Sub(value.start) >= time.Minute { delete(h.limits, key) }
			}
			if len(h.limits) >= maxRateLimitEntries {
				w.Header().Set("Retry-After","60")
				writeJSON(w,http.StatusTooManyRequests,map[string]string{"error":"request unavailable"})
				return false
			}
		}
		h.limits[ip]=rateWindow{start:now,count:1}
		return true
	}
	if now.Sub(window.start)>=time.Minute { h.limits[ip]=rateWindow{start:now,count:1}; return true }
	if window.count>=12 { w.Header().Set("Retry-After","60"); writeJSON(w,http.StatusTooManyRequests,map[string]string{"error":"request unavailable"}); return false }
	window.count++; h.limits[ip]=window; return true
}
func clientIP(remote string) string {
	host,_,err:=net.SplitHostPort(remote); if err!=nil{return "unknown"}
	if ip:=net.ParseIP(host); ip!=nil{return ip.String()}; return "unknown"
}
func decodeRequest(w http.ResponseWriter,r *http.Request,dst any) bool {
	r.Body=http.MaxBytesReader(w,r.Body,maxActivationRequestBytes)
	decoder:=json.NewDecoder(r.Body); decoder.DisallowUnknownFields()
	if err:=decoder.Decode(dst); err!=nil { writeJSON(w,http.StatusBadRequest,map[string]string{"error":"invalid request"}); return false }
	var extra any
	if err:=decoder.Decode(&extra); !errors.Is(err,io.EOF) { writeJSON(w,http.StatusBadRequest,map[string]string{"error":"invalid request"}); return false }
	return true
}
func writeJSON(w http.ResponseWriter,status int,value any) {
	w.Header().Set("Content-Type","application/json"); w.WriteHeader(status); _=json.NewEncoder(w).Encode(value)
}
func randomUUID() (string,error) {
	b:=make([]byte,16); if _,err:=rand.Read(b); err!=nil{return "",err}
	b[6]=(b[6]&0x0f)|0x40; b[8]=(b[8]&0x3f)|0x80
	s:=hex.EncodeToString(b); return s[:8]+"-"+s[8:12]+"-"+s[12:16]+"-"+s[16:20]+"-"+s[20:],nil
}
func fakeChallenge(now time.Time) (DeviceChallenge,error) {
	id,err:=randomUUID(); if err!=nil{return DeviceChallenge{},err}
	nonce:=make([]byte,32); if _,err=rand.Read(nonce); err!=nil{return DeviceChallenge{},err}
	return DeviceChallenge{ID:id,Nonce:base64.RawURLEncoding.EncodeToString(nonce),ExpiresAt:now.Add(DeviceChallengeTTL)},nil
}
func (h *activationHTTP) createChallenge(w http.ResponseWriter,r *http.Request) {
	if !h.allow(w,r){return}
	var req challengeRequest; if !decodeRequest(w,r,&req){return}
	_,canonical,err:=ParseDevicePublicKey(req.PublicKey)
	if err!=nil { writeJSON(w,http.StatusBadRequest,map[string]string{"error":"request unavailable"}); return }
	if h.db==nil || len(h.pepper)<32 { writeJSON(w,http.StatusServiceUnavailable,map[string]string{"error":"service unavailable"}); return }
	thumb:=DeviceThumbprint(canonical)
	digest,codeErr:=CodeDigest(strings.TrimSpace(req.ActivationCode),h.pepper)
	var challenge DeviceChallenge
	if codeErr==nil { challenge,err=CreateDeviceChallenge(r.Context(),h.db,digest,thumb) }
	if codeErr!=nil || errors.Is(err,ErrSubscriptionInactive) { challenge,err=fakeChallenge(h.now()) }
	if err!=nil { writeJSON(w,http.StatusServiceUnavailable,map[string]string{"error":"service unavailable"}); return }
	writeJSON(w,http.StatusAccepted,challengeResponse{ChallengeID:challenge.ID,Nonce:challenge.Nonce,ExpiresAt:challenge.ExpiresAt})
}
func (h *activationHTTP) claim(w http.ResponseWriter,r *http.Request) {
	if !h.allow(w,r){return}
	var req claimRequest; if !decodeRequest(w,r,&req){return}
	thumb,canonical,nonce,err:=VerifyClaimProof(req.PublicKey,req.ChallengeID,req.Nonce,req.Signature)
	if err!=nil { writeJSON(w,http.StatusBadRequest,map[string]string{"error":"claim unavailable"}); return }
	digest,err:=CodeDigest(strings.TrimSpace(req.ActivationCode),h.pepper)
	if err!=nil { writeJSON(w,http.StatusBadRequest,map[string]string{"error":"claim unavailable"}); return }
	if h.db==nil || len(h.pepper)<32 { writeJSON(w,http.StatusServiceUnavailable,map[string]string{"error":"service unavailable"}); return }
	refresh,refreshHash,err:=NewOpaqueToken()
	if err!=nil { writeJSON(w,http.StatusServiceUnavailable,map[string]string{"error":"service unavailable"}); return }
	expires:=h.now().UTC().Add(30*24*time.Hour)
	_,err=ClaimDevice(r.Context(),h.db,digest,req.ChallengeID,nonce,thumb,canonical,refreshHash[:],expires,clientIP(r.RemoteAddr))
	if err!=nil {
		if errors.Is(err,ErrDeviceAlreadyBound){writeJSON(w,http.StatusConflict,map[string]string{"error":"claim unavailable"});return}
		if errors.Is(err,ErrSubscriptionInactive) || errors.Is(err,ErrChallengeInvalid) {
			writeJSON(w,http.StatusBadRequest,map[string]string{"error":"claim unavailable"});return
		}
		writeJSON(w,http.StatusServiceUnavailable,map[string]string{"error":"service unavailable"});return
	}
	writeJSON(w,http.StatusOK,claimResponse{RefreshToken:refresh,RefreshExpiresAt:expires,SubscriptionStatus:"active"})
}
