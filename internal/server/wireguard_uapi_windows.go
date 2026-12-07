//go:build windows

package server

import (
	"net"

	"golang.zx2c4.com/wireguard/ipc"
)

func listenWireGuardUAPI(ifaceName string) (net.Listener, error) {
	return ipc.UAPIListen(ifaceName)
}
