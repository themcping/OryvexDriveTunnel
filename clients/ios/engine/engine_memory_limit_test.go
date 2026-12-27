package engine

import (
	"runtime/debug"
	"testing"
)

func TestEngineConfiguresMemoryLimitBelowJetsamCeiling(t *testing.T) {
	const jetsamCeilingBytes int64 = 50 << 20

	prevLimit := debug.SetMemoryLimit(-1)
	prevGC := debug.SetGCPercent(-1)
	debug.SetGCPercent(prevGC)
	t.Cleanup(func() {
		debug.SetMemoryLimit(prevLimit)
		debug.SetGCPercent(prevGC)
	})

	configureMemoryLimit()

	gotLimit := debug.SetMemoryLimit(-1)
	if gotLimit != iosEngineSoftMemoryLimitBytes {
		t.Fatalf("memory limit = %d, want %d", gotLimit, iosEngineSoftMemoryLimitBytes)
	}
	if gotLimit <= 0 || gotLimit >= jetsamCeilingBytes {
		t.Fatalf("memory limit = %d must be strictly between 0 and %d", gotLimit, jetsamCeilingBytes)
	}

	gotGC := debug.SetGCPercent(iosEngineGCPercent)
	if gotGC != iosEngineGCPercent {
		t.Fatalf("GOGC = %d, want %d", gotGC, iosEngineGCPercent)
	}
}
