package libcore

import (
 "net/http"
 "net/http/httptest"
 "sync/atomic"
 "testing"
)

func TestNemuRTT(t *testing.T) {
 var requests atomic.Int32
 srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request){
   requests.Add(1)
   w.WriteHeader(http.StatusNoContent)
 }))
 defer srv.Close()
 ms, err := UrlTest(nil, srv.URL, 3000)
 if err != nil || ms < 0 || requests.Load()!=2 { t.Fatalf("RTT %d, requests %d, error %v",ms,requests.Load(),err) }
 if _, err := UrlTest(nil, "file:///bad", 3000); err==nil { t.Fatal("invalid scheme accepted") }
}
