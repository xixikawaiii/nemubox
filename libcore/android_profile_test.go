package libcore

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"testing"

	"github.com/sagernet/sing-box/nekoutils"
	"github.com/matsuridayo/libneko/neko_log"
)

// Construct the same options that Android sends without opening a VPN device.
func TestAndroidProfileStacks(t *testing.T) {
	for _, stack := range []string{"system", "gvisor", "mixed"} {
		t.Run(stack, func(t *testing.T) {
			config := fmt.Sprintf(`{
    "inbounds":[{"type":"tun","tag":"tun-in","mtu":9000,"stack":"%s","endpoint_independent_nat":true,
       "inet4_address":["172.19.0.1/28"],"inet6_address":["fdfe:dcba:9876::1/126"],"sniff":true}],
    "outbounds":[{"type":"direct","tag":"proxy","domain_strategy":"prefer_ipv4"},{"type":"direct","tag":"direct"}],
    "dns":{"servers":[{"tag":"dns-block","address":"rcode://success"},{"tag":"dns-local","address":"local","detour":"direct"},
      {"tag":"dns-direct","address":"223.5.5.5","address_resolver":"dns-local","detour":"direct","strategy":"prefer_ipv6"},
      {"tag":"dns-remote","address":"https://1.1.1.1/dns-query","address_resolver":"dns-direct","strategy":"ipv6_only"}],
      "rules":[{"outbound":["any"],"server":"dns-direct"}],"final":"dns-remote","independent_cache":true},
    "route":{"auto_detect_interface":true,"final":"proxy","rules":[{"protocol":["dns"],"action":"hijack-dns"},{"port":[53],"action":"hijack-dns"}]}
   }`, stack)
			b, err := NewSingBoxInstance(config, nil)
			if err != nil {
				t.Fatal(err)
			}
			if err := b.Close(); err != nil {
				t.Fatal(err)
			}
		})
	}
}

// Exercise the Android bridge with loopback traffic only.
func TestAndroidSelectorRTT(t *testing.T) {
	neko_log.SetupLog(50 * 1024, filepath.Join(t.TempDir(), "neko.log"))
	previous := nekoutils.Selector_OnProxySelected
	var selected string
	nekoutils.Selector_OnProxySelected = func(group, tag string) { selected = group + "/" + tag }
	defer func() { nekoutils.Selector_OnProxySelected = previous }()
	b, err := NewSingBoxInstance(`{"outbounds":[{"type":"selector","tag":"proxy","outbounds":["A","B"],"default":"A","interrupt_exist_connections":false},{"type":"direct","tag":"A"},{"type":"direct","tag":"B"}],"route":{"final":"proxy"}}`, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer b.Close()
	if err := b.Start(); err != nil {
		t.Fatal(err)
	}
	if !b.SelectOutbound("B") || selected != "proxy/B" {
		t.Fatal("select")
	}
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(http.StatusNoContent) }))
	defer srv.Close()
	if ms, err := UrlTest(b, srv.URL, 3000); err != nil || ms < 0 {
		t.Fatalf("selector RTT: %d, %v", ms, err)
	}
}
