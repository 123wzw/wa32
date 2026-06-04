package txcoordinator

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io/ioutil"
	"net/http"
	"time"
	"github.com/google/uuid"
)

type Client struct {
	BaseURL     string
	ServiceName string
	APIKey      string
	HTTPClient  *http.Client
}

type ParticipantInfo struct {
	ParticipantID string `json:"participantId"`
	ServiceName   string `json:"serviceName"`
	TryURL        string `json:"tryUrl"`
	ConfirmURL    string `json:"confirmUrl"`
	CancelURL     string `json:"cancelUrl"`
	CommitURL     string `json:"commitUrl"`
	RollbackURL   string `json:"rollbackUrl"`
	CompensateURL string `json:"compensateUrl"`
	RequestData   string `json:"requestData"`
	Order         int    `json:"order"`
	Timeout       int    `json:"timeout"`
}

type TransactionCreateRequest struct {
	TransactionType string            `json:"transactionType"`
	BusinessID      string            `json:"businessId"`
	IdempotentKey   string            `json:"idempotentKey"`
	Timeout         int64             `json:"timeout"`
	Participants    []ParticipantInfo `json:"participants"`
}

type TransactionResponse struct {
	TxID            string                   `json:"txId"`
	TransactionType string                 `json:"transactionType"`
	Status          string                 `json:"status"`
	BusinessID      string                 `json:"businessId"`
	IdempotentKey   string                 `json:"idempotentKey"`
	CreateTime      time.Time              `json:"createTime"`
	UpdateTime      time.Time              `json:"updateTime"`
	ExpireTime      time.Time              `json:"expireTime"`
	RetryCount      int                    `json:"retryCount"`
	ErrorMsg        string                 `json:"errorMsg"`
}

type ClientConfig struct {
	BaseURL        string
	ServiceName    string
	APIKey         string
	ConnectTimeout time.Duration
	ReadTimeout    time.Duration
}

func NewClient(config ClientConfig) *Client {
	if config.BaseURL == "" {
		config.BaseURL = "http://localhost:8080"
	}
	if config.ConnectTimeout == 0 {
		config.ConnectTimeout = 10 * time.Second
	}
	if config.ReadTimeout == 0 {
		config.ReadTimeout = 30 * time.Second
	}

	return &Client{
		BaseURL:     config.BaseURL,
		ServiceName: config.ServiceName,
		APIKey:      config.APIKey,
		HTTPClient: &http.Client{
			Timeout: config.ReadTimeout,
			Transport: &http.Transport{
				MaxIdleConns:        100,
				IdleConnTimeout:     90 * time.Second,
				TLSHandshakeTimeout: 10 * time.Second,
			},
		},
	}
}

func (c *Client) CreateTccTransaction(businessID, idempotentKey string, participants []ParticipantInfo) (*TransactionResponse, error) {
	return c.createTransaction(businessID, idempotentKey, "TCC", participants, 60)
}

func (c *Client) CreateSagaTransaction(businessID, idempotentKey string, participants []ParticipantInfo) (*TransactionResponse, error) {
	return c.createTransaction(businessID, idempotentKey, "SAGA", participants, 60)
}

func (c *Client) CreateXaTransaction(businessID, idempotentKey string, participants []ParticipantInfo) (*TransactionResponse, error) {
	return c.createTransaction(businessID, idempotentKey, "XA", participants, 60)
}

func (c *Client) createTransaction(businessID, idempotentKey, txType string, participants []ParticipantInfo, timeout int64) (*TransactionResponse, error) {
	for i := range participants {
		if participants[i].Order == 0 {
			participants[i].Order = i + 1
		}
	}

	req := TransactionCreateRequest{
		TransactionType: txType,
		BusinessID:      businessID,
		IdempotentKey:   idempotentKey,
		Timeout:         timeout,
		Participants:    participants,
	}

	var resp TransactionResponse
	err := c.Post("/api/v1/transactions", req, &resp)
	return &resp, err
}

func (c *Client) GetTransaction(txID string) (*TransactionResponse, error) {
	var resp TransactionResponse
	err := c.Get("/api/v1/transactions/"+txID, &resp)
	return &resp, err
}

func (c *Client) CommitTransaction(txID string) error {
	return c.Post("/api/v1/transactions/"+txID+"/commit", nil, nil)
}

func (c *Client) RollbackTransaction(txID string) error {
	return c.Post("/api/v1/transactions/"+txID+"/rollback", nil, nil)
}

func (c *Client) GetDashboard() (map[string]interface{}, error) {
	var resp map[string]interface{}
	err := c.Get("/api/v1/monitor/dashboard", &resp)
	return resp, err
}

func (c *Client) GetActiveAlerts() ([]map[string]interface{}, error) {
	var resp []map[string]interface{}
	err := c.Get("/api/v1/monitor/alerts/active", &resp)
	return resp, err
}

func (c *Client) GetClusterNodes() ([]map[string]interface{}, error) {
	var resp []map[string]interface{}
	err := c.Get("/api/v1/monitor/cluster/nodes", &resp)
	return resp, err
}

func (c *Client) GetTrace(traceID string) (map[string]interface{}, error) {
	var resp map[string]interface{}
	err := c.Get("/api/v1/monitor/trace/"+traceID, &resp)
	return resp, err
}

func (c *Client) HealthCheck() (map[string]interface{}, error) {
	var resp map[string]interface{}
	err := c.Get("/api/v1/monitor/health", &resp)
	return resp, err
}

func (c *Client) Get(path string, result interface{}) error {
	return c.doRequest("GET", path, nil, result)
}

func (c *Client) Post(path string, body interface{}, result interface{}) error {
	return c.doRequest("POST", path, body, result)
}

func (c *Client) doRequest(method, path string, body interface{}, result interface{}) error {
	var reqBody []byte
	var err error

	if body != nil {
		reqBody, err = json.Marshal(body)
		if err != nil {
			return fmt.Errorf("marshal request failed: %w", err)
		}
	}

	req, err := http.NewRequest(method, c.BaseURL+path, bytes.NewBuffer(reqBody))
	if err != nil {
		return fmt.Errorf("create request failed: %w", err)
	}

	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Service-Name", c.ServiceName)
	req.Header.Set("X-Trace-Id", uuid.New().String())

	if c.APIKey != "" {
		req.Header.Set("X-API-Key", c.APIKey)
	}

	resp, err := c.HTTPClient.Do(req)
	if err != nil {
		return fmt.Errorf("request failed: %w", err)
	}
	defer resp.Body.Close()

	respBody, err := ioutil.ReadAll(resp.Body)
	if err != nil {
		return fmt.Errorf("read response failed: %w", err)
	}

	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return fmt.Errorf("request failed with status %d: %s", resp.StatusCode, string(respBody))
	}

	if result != nil && len(respBody) > 0 {
		if err := json.Unmarshal(respBody, result); err != nil {
			return fmt.Errorf("parse response failed: %w, body: %s", err, string(respBody))
		}
	}

	return nil
}

func (c *Client) Close() {
	c.HTTPClient.CloseIdleConnections()
}
