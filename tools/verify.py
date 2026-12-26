"""Local integration tests. Creates isolated demo accounts and orders, never calls a paid model."""
from http.client import HTTPConnection
from decimal import Decimal
import json
import os
import time
import uuid


def verify(ai=False, web_port=None):
    client = HTTPConnection("127.0.0.1", web_port or 8080, timeout=20)
    suffix = uuid.uuid4().hex[:12]

    def call(path, token=None, body=None, method=None, expected=200):
        headers = {"Content-Type": "application/json"}
        if web_port:
            headers["Origin"] = f"http://127.0.0.1:{web_port}"
        if token:
            headers["Authorization"] = "Bearer " + token
        client.request(method or ("POST" if body is not None else "GET"), "/api/" + path,
                       None if body is None else json.dumps(body), headers)
        response = client.getresponse()
        result = json.loads(response.read())
        if result.get("code") != expected:
            raise AssertionError((path, response.status, result.get("code"), result.get("message")))
        return result.get("data")

    def login(username, create=True):
        credentials = {"username": username, "password": "demo"+suffix if create else os.environ.get("SHOP_ADMIN_PASSWORD","123456")}
        if create:
            call("user/register", body=credentials)
        return call("auth/login", body=credentials)["token"]

    call("user/info", expected=401)
    admin = login("admin", False)
    buyer = login("buyer"+suffix)
    other = login("other"+suffix)
    call("order/stats", buyer, expected=403)
    assert call("user/info", buyer)["role"] == "USER"
    address = dict(receiverName="演示", receiverPhone="13800000000", address="演示路 1 号", isDefault=1)
    aid = call("user/address", buyer, address)
    assert call("user/address/list", buyer)[0]["id"] == aid
    call("user/address/"+aid, buyer, address, "PUT")
    call("user/address/"+aid+"/default", buyer, method="PUT")
    print("PASS accounts, authorization and address", flush=True)

    category = call("category", admin, dict(name="demo"+suffix, parentId="0", status=1, sort=9))
    product = dict(categoryId=category, name="demo"+suffix, price=12.34, stock=10, status=1)
    pid = call("product", admin, product)
    assert isinstance(pid, str)
    path = "product/"+pid
    product["version"] = call(path+"/fresh")["version"]
    call(path, admin, product, "PUT")
    call(path+"/status?status=1", admin, method="PUT")
    product["version"] = call(path+"/fresh")["version"]
    assert call(path)["stock"] == 10
    assert call("product/page?keyword=demo"+suffix)["records"][0]["id"] == pid
    assert call("product/ids?ids="+pid)[0]["id"] == pid
    call("cart", buyer, dict(productId=pid, quantity=1))
    cart = call("cart/list", buyer)[0]
    row = "cart/"+cart["id"]
    call(row+"/quantity", buyer, {"quantity": 2}, "PUT")
    call(row+"/selected?selected=false", buyer, method="PUT")
    call("cart/select-all?selected=true", buyer, method="PUT")
    print("PASS product, category and cart", flush=True)

    request = dict(addressId=aid, requestId="checkout"+suffix)
    order = call("order", buyer, request)
    assert Decimal(str(order["totalAmount"])) == Decimal("24.68")
    assert call("order", buyer, request)["id"] == order["id"]
    assert not call("cart/list", buyer)
    call(path, admin, method="DELETE", expected=3006)
    call(path, admin, product, "PUT", expected=3005)
    assert call(path+"/fresh")["stock"] == 8
    order_path = "order/"+order["id"]
    call(order_path, other, expected=403)
    assert call(order_path+"/pay", buyer, {})["orderStatus"] == 1
    call(order_path+"/ship", buyer, {}, expected=403)
    assert call(order_path+"/ship", admin, {})["orderStatus"] == 2
    assert call(order_path+"/complete", admin, {})["orderStatus"] == 3
    assert call("order/page?orderStatus=3", buyer)["records"][0]["items"][0]["productId"] == pid
    print("PASS checkout replay, payment, ownership, shipping and completion", flush=True)

    for action, actor in [("cancel",buyer), ("admin-cancel",admin)]:
        request.update(requestId=action+suffix, buyNowProductId=pid, buyNowQuantity=1)
        order = call("order", buyer, request)
        assert call(path+"/fresh")["stock"] == 7
        cancelled = call("order/"+order["id"]+"/"+action, actor, {})
        assert cancelled["orderStatus"] == 4
        assert call(path+"/fresh")["stock"] == 8
    assert len(call("order/stats",admin)["trend"]) == 30
    call(path, admin, method="DELETE")
    call("category/"+category, admin, method="DELETE")
    call("user/address/"+aid, buyer, method="DELETE")
    print("PASS direct purchase, both cancellation paths, inventory restore and statistics", flush=True)

    if ai:
        health = call("agent/health")
        assert health["healthy"], health
        call("agent/knowledge/list", buyer, expected=403)
        call("agent/knowledge/list", admin)
        call("agent/tool/list", admin)
        guest = call("agent/chat", body={"content":"hello"})
        assert guest["guest_token"]
        call("agent/chat", body=dict(content="hello", session_id=guest["session_id"],guest_token=guest["guest_token"]))
        reply = call("agent/chat", buyer, {"content":"hello"})
        sid = reply["session_id"]
        assert any(s["id"]==sid for s in call("agent/session/list", buyer))
        for _ in range(15):
            if len(call("agent/session/"+sid+"/messages", buyer))>=2:
                break
            time.sleep(.4)
        else:
            raise AssertionError("messages missing")
        call("agent/session/delete/"+sid, buyer, method="DELETE")
        print("PASS assistant health, guest credential, session, persistence and admin access", flush=True)

    call("auth/logout", buyer, {})
    call("user/info", buyer, expected=401)
    client.close()
    print("PASS logout", flush=True)
