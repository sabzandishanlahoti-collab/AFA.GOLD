package main

import (
	"context"
	"database/sql"
	"embed"
	"errors"
	"fmt"
	"log"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"

	_ "github.com/jackc/pgx/v5/stdlib"
	"github.com/sabzandishanlahoti-collab/afa-gold/server/internal/activation"
)

//go:embed ../../migrations/*.sql
var migrations embed.FS

func main() {
	if err := run(); err != nil { log.Fatal(err) }
}

func run() error {
	dsn := strings.TrimSpace(os.Getenv("DATABASE_URL"))
	pepper := os.Getenv("AFA_ACTIVATION_PEPPER")
	addr := strings.TrimSpace(os.Getenv("AFA_HTTP_ADDR"))
	if addr == "" { addr = ":8080" }
	if dsn == "" { return errors.New("DATABASE_URL is required") }
	if len(pepper) < 32 { return errors.New("AFA_ACTIVATION_PEPPER must be at least 32 bytes") }

	db, err := sql.Open("pgx", dsn)
	if err != nil { return fmt.Errorf("open database: %w", err) }
	defer db.Close()
	db.SetMaxOpenConns(10)
	db.SetMaxIdleConns(5)
	db.SetConnMaxLifetime(30*time.Minute)

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	if err := db.PingContext(ctx); err != nil { return fmt.Errorf("database ping: %w", err) }
	migration, err := migrations.ReadFile("../../migrations/001_subscription_security.sql")
	if err != nil { return fmt.Errorf("read migration: %w", err) }
	if _, err := db.ExecContext(ctx, string(migration)); err != nil { return fmt.Errorf("apply migration: %w", err) }

	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.WriteHeader(http.StatusOK)
		_, _ = w.Write([]byte("ok"))
	})
	mux.Handle("/v1/", activation.NewActivationHTTPHandler(db, []byte(pepper)))
	server := &http.Server{Addr: addr, Handler: mux, ReadHeaderTimeout: 5*time.Second, ReadTimeout: 10*time.Second, WriteTimeout: 15*time.Second, IdleTimeout: 60*time.Second}

	sigCtx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	errCh := make(chan error, 1)
	go func(){ errCh <- server.ListenAndServe() }()
	select {
	case err := <-errCh:
		if errors.Is(err, http.ErrServerClosed) { return nil }
		return err
	case <-sigCtx.Done():
		shutdownCtx, shutdownCancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer shutdownCancel()
		if err := server.Shutdown(shutdownCtx); err != nil { return fmt.Errorf("shutdown: %w", err) }
		return nil
	}
}
