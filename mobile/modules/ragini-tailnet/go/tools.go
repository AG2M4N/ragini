//go:build tools

package tailnet

// Keeps golang.org/x/mobile in go.mod: `gomobile bind` needs its bind package
// in the module being bound, and build.sh installs gomobile at this version.
import (
	_ "golang.org/x/mobile/bind"
	_ "golang.org/x/mobile/cmd/gobind"
	_ "golang.org/x/mobile/cmd/gomobile"
)
