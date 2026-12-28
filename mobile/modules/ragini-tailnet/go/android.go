//go:build android

package tailnet

// Android does not let an app list the phone's network interfaces the way Go's
// net package does (it fails with "netlinkrib: permission denied"), and
// Tailscale needs that list to start. This Tailscale feature supplies a
// stand-in interface built from the phone's outbound address instead. Tailscale
// registers it automatically only for non-cgo Android builds; a gomobile build
// uses cgo, so it is imported explicitly here.
import _ "tailscale.com/feature/androidbin"
