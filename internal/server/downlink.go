package server

import (
	"net"
	"sync"
	"sync/atomic"
	"time"
)

const (
	downlinkMaxDwellMS   = 15
	downlinkWriteTimeout = 3 * time.Second
)

var downlinkBufferPool = sync.Pool{New: func() any { return new([2048]byte) }}

type downlinkPacket struct {
	buffer *[2048]byte
	size   int
}

type downlinkWorker struct {
	conn     net.Conn
	sendCh   chan downlinkPacket
	done     chan struct{}
	stopOnce sync.Once
	stopped  atomic.Bool
}

func newDownlinkWorker(conn net.Conn, queueSize int, written func(int, error)) *downlinkWorker {
	w := &downlinkWorker{conn: conn, sendCh: make(chan downlinkPacket, queueSize), done: make(chan struct{})}
	go w.run(written)
	return w
}

func (w *downlinkWorker) run(written func(int, error)) {
	defer close(w.done)
	for pkt := range w.sendCh {
		if !w.stopped.Load() {
			_ = w.conn.SetWriteDeadline(time.Now().Add(downlinkWriteTimeout))
			n, err := w.conn.Write(pkt.buffer[:pkt.size])
			written(n, err)
			if err != nil {
				w.stopped.Store(true)
				_ = w.conn.Close()
			}
		} else {
			written(0, net.ErrClosed)
		}
		downlinkBufferPool.Put(pkt.buffer)
	}
}

// The owner removes the worker under its scheduler lock before stopping it.
func (w *downlinkWorker) stop() {
	w.stopOnce.Do(func() {
		w.stopped.Store(true)
		close(w.sendCh)
		_ = w.conn.Close()
		<-w.done
	})
}

type downlinkGroup struct {
	workers          []*downlinkWorker
	rrIndex, rrCount int
	chunkStartTs     int64
}

// The caller holds the lock that protects membership for the whole enqueue.
func (g *downlinkGroup) enqueue(payload []byte) bool {
	if len(g.workers) == 0 {
		return false
	}
	now := time.Now().UnixMilli()
	if g.chunkStartTs != 0 && now-g.chunkStartTs >= downlinkMaxDwellMS {
		g.advance()
	}
	pkt := downlinkPacket{buffer: downlinkBufferPool.Get().(*[2048]byte), size: len(payload)}
	copy(pkt.buffer[:], payload)
	preferred := g.rrIndex
	for offset := 0; offset < len(g.workers); offset++ {
		index := (preferred + offset) % len(g.workers)
		w := g.workers[index]
		if w.stopped.Load() {
			continue
		}
		select {
		case w.sendCh <- pkt:
			if index != preferred {
				g.rrIndex, g.rrCount, g.chunkStartTs = index, 0, 0
			}
			if g.chunkStartTs == 0 {
				g.chunkStartTs = now
			}
			g.rrCount++
			if g.rrCount >= downlinkChunkSizeFor(pkt.size) {
				g.advance()
			}
			return true
		default:
		}
	}
	downlinkBufferPool.Put(pkt.buffer)
	g.advance()
	return false
}

func (g *downlinkGroup) advance() {
	g.rrIndex = (g.rrIndex + 1) % len(g.workers)
	g.rrCount = 0
	g.chunkStartTs = 0
}

func (g *downlinkGroup) remove(w *downlinkWorker) {
	for i, candidate := range g.workers {
		if w == candidate {
			copy(g.workers[i:], g.workers[i+1:])
			g.workers[len(g.workers)-1] = nil
			g.workers = g.workers[:len(g.workers)-1]
			break
		}
	}
	if g.rrIndex >= len(g.workers) {
		g.rrIndex = 0
	}
	g.rrCount, g.chunkStartTs = 0, 0
}

func downlinkChunkSizeFor(pktSize int) int {
	switch {
	case pktSize > 1100:
		return 64
	case pktSize >= 701:
		return 24
	case pktSize >= 301:
		return 8
	case pktSize >= 101:
		return 3
	default:
		return 1
	}
}
