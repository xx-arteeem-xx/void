//go:build android

package main

/* #include <stdlib.h> */
import "C"
import (
	"encoding/json"
	"github.com/xx-arteeem-xx/void/internal/engine"
	"sync"
)

var guard sync.Mutex
var runtimeEngine *engine.Engine

//export voidcore_start
func voidcore_start(path *C.char) *C.char {
	guard.Lock()
	defer guard.Unlock()
	if runtimeEngine == nil {
		e, err := engine.Open(C.GoString(path))
		if err != nil {
			b, _ := json.Marshal(map[string]string{"error": err.Error()})
			return C.CString(string(b))
		}
		runtimeEngine = e
	}
	return C.CString("{}")
}

//export voidcore_call
func voidcore_call(input *C.char) *C.char {
	guard.Lock()
	e := runtimeEngine
	guard.Unlock()
	if e == nil {
		return C.CString(`{"error":"Сервис ещё запускается"}`)
	}
	return C.CString(e.Call(C.GoString(input)))
}

//export voidcore_event
func voidcore_event() *C.char {
	guard.Lock()
	e := runtimeEngine
	guard.Unlock()
	if e == nil {
		return C.CString("{}")
	}
	return C.CString(e.Event())
}
func main() {}
