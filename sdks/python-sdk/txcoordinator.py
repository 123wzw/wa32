import requests
import json
import uuid
import time
from typing import List, Dict, Optional, Any
from dataclasses import dataclass, field
from datetime import datetime


@dataclass
class ParticipantInfo:
    service_name: str
    try_url: Optional[str] = None
    confirm_url: Optional[str] = None
    cancel_url: Optional[str] = None
    commit_url: Optional[str] = None
    rollback_url: Optional[str] = None
    compensate_url: Optional[str] = None
    request_data: Optional[str] = None
    participant_id: Optional[str] = None
    order: Optional[int] = None
    timeout: Optional[int] = None

    def to_dict(self) -> Dict:
        return {
            "participantId": self.participant_id or str(uuid.uuid4()),
            "serviceName": self.service_name,
            "tryUrl": self.try_url,
            "confirmUrl": self.confirm_url,
            "cancelUrl": self.cancel_url,
            "commitUrl": self.commit_url,
            "rollbackUrl": self.rollback_url,
            "compensateUrl": self.compensate_url,
            "requestData": self.request_data,
            "order": self.order,
            "timeout": self.timeout,
        }


@dataclass
class TransactionResponse:
    tx_id: str
    transaction_type: str
    status: str
    business_id: str
    idempotent_key: Optional[str] = None
    create_time: Optional[datetime] = None
    update_time: Optional[datetime] = None
    expire_time: Optional[datetime] = None
    retry_count: int = 0
    error_msg: Optional[str] = None

    @classmethod
    def from_dict(cls, data: Dict) -> "TransactionResponse":
        return cls(
            tx_id=data.get("txId"),
            transaction_type=data.get("transactionType"),
            status=data.get("status"),
            business_id=data.get("businessId"),
            idempotent_key=data.get("idempotentKey"),
            create_time=datetime.fromisoformat(data["createTime"]) if data.get("createTime") else None,
            update_time=datetime.fromisoformat(data["updateTime"]) if data.get("updateTime") else None,
            expire_time=datetime.fromisoformat(data["expireTime"]) if data.get("expireTime") else None,
            retry_count=data.get("retryCount", 0),
            error_msg=data.get("errorMsg"),
        )


class TxCoordinatorClient:
    def __init__(
        self,
        base_url: str = "http://localhost:8080",
        service_name: str = "unknown",
        api_key: Optional[str] = None,
        connect_timeout: int = 10,
        read_timeout: int = 30,
    ):
        self.base_url = base_url.rstrip("/")
        self.service_name = service_name
        self.api_key = api_key
        self.timeout = (connect_timeout, read_timeout)
        self.session = requests.Session()
        self.session.headers.update({
            "Content-Type": "application/json",
            "X-Service-Name": service_name,
        })
        if api_key:
            self.session.headers["X-API-Key"] = api_key

    def _generate_trace_id(self) -> str:
        return str(uuid.uuid4()).replace("-", "")

    def _request(self, method: str, path: str, **kwargs) -> Any:
        url = f"{self.base_url}{path}"
        headers = kwargs.pop("headers", {})
        headers["X-Trace-Id"] = self._generate_trace_id()

        try:
            response = self.session.request(
                method, url, headers=headers, timeout=self.timeout, **kwargs)
            response.raise_for_status()

            if response.content:
                return response.json()
            return None
        except requests.exceptions.RequestException as e:
            raise Exception(f"Request failed: {e}")

    def create_tcc_transaction(
        self,
        business_id: str,
        idempotent_key: str,
        participants: List[ParticipantInfo],
        timeout: int = 60,
    ) -> TransactionResponse:
        return self._create_transaction(business_id, idempotent_key, "TCC", participants, timeout)

    def create_saga_transaction(
        self,
        business_id: str,
        idempotent_key: str,
        participants: List[ParticipantInfo],
        timeout: int = 60,
    ) -> TransactionResponse:
        return self._create_transaction(business_id, idempotent_key, "SAGA", participants, timeout)

    def create_xa_transaction(
        self,
        business_id: str,
        idempotent_key: str,
        participants: List[ParticipantInfo],
        timeout: int = 60,
    ) -> TransactionResponse:
        return self._create_transaction(business_id, idempotent_key, "XA", participants, timeout)

    def _create_transaction(
        self,
        business_id: str,
        idempotent_key: str,
        transaction_type: str,
        participants: List[ParticipantInfo],
        timeout: int,
    ) -> TransactionResponse:
        for i, p in enumerate(participants):
            if p.order is None:
                p.order = i + 1

        body = {
            "transactionType": transaction_type,
            "businessId": business_id,
            "idempotentKey": idempotent_key,
            "timeout": timeout,
            "participants": [p.to_dict() for p in participants],
        }

        data = self._request("POST", "/api/v1/transactions", json=body)
        return TransactionResponse.from_dict(data)

    def get_transaction(self, tx_id: str) -> TransactionResponse:
        data = self._request("GET", f"/api/v1/transactions/{tx_id}")
        return TransactionResponse.from_dict(data)

    def commit_transaction(self, tx_id: str) -> None:
        self._request("POST", f"/api/v1/transactions/{tx_id}/commit")

    def rollback_transaction(self, tx_id: str) -> None:
        self._request("POST", f"/api/v1/transactions/{tx_id}/rollback")

    def manual_commit(self, tx_id: str, operator: str = "admin", remark: str = "") -> Dict:
        return self._request(
            "POST",
            f"/api/v1/monitor/transactions/{tx_id}/commit",
            json={"operator": operator, "remark": remark},
        )

    def manual_rollback(self, tx_id: str, operator: str = "admin", remark: str = "") -> Dict:
        return self._request(
            "POST",
            f"/api/v1/monitor/transactions/{tx_id}/rollback",
            json={"operator": operator, "remark": remark},
        )

    def manual_retry(self, tx_id: str, operator: str = "admin", remark: str = "") -> Dict:
        return self._request(
            "POST",
            f"/api/v1/monitor/transactions/{tx_id}/retry",
            json={"operator": operator, "remark": remark},
        )

    def get_dashboard(self) -> Dict:
        return self._request("GET", "/api/v1/monitor/dashboard")

    def get_active_alerts(self) -> List[Dict]:
        return self._request("GET", "/api/v1/monitor/alerts/active")

    def get_cluster_nodes(self) -> List[Dict]:
        return self._request("GET", "/api/v1/monitor/cluster/nodes")

    def get_trace(self, trace_id: str) -> Dict:
        return self._request("GET", f"/api/v1/monitor/trace/{trace_id}")

    def health_check(self) -> Dict:
        return self._request("GET", "/api/v1/monitor/health")

    def close(self) -> None:
        self.session.close()

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc_val, exc_tb):
        self.close()
