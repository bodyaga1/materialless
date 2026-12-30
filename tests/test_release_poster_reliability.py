"""Offline regression tests for publication receipts, preflight and compact captions."""
import asyncio
import hashlib
import json
from types import SimpleNamespace
from unittest.mock import patch

import pytest
import requests

from Tools.release_poster import publish_release as poster

REPO = "https://github.com/bodyaga1/materialless"
SETTINGS = poster.TelegramSettings("123:DO_NOT_LOG", 123, "SECRET_HASH", "@PublicChannel", None)


class Response:
    def __init__(self, status, result=None, retry_after=None):
        self.status_code = status
        self.result = result
        self.retry_after = retry_after

    def raise_for_status(self):
        if self.status_code != 200:
            raise requests.HTTPError("secret URL: " + SETTINGS.token)

    def json(self):
        if self.status_code != 200:
            return {"ok": False, "error_code": self.status_code,
                    "description": "Never print " + SETTINGS.token,
                    "parameters": {"retry_after": self.retry_after}}
        return {"ok": True, "result": self.result}


class HTTP:
    def __init__(self, *, preflight=(), photo=None):
        self.responses = list(preflight)
        self.photo = photo
        self.actions = []

    def post(self, url, **kwargs):
        name = url.rsplit("/", 1)[-1]
        self.actions.append(name)
        if name == "getChat":
            if self.responses:
                response = self.responses.pop(0)
                if isinstance(response, Exception):
                    raise response
                return response
            return Response(200, {"id": -10012345, "type": "channel", "username": "PublicChannel"})
        if name == "getMe":
            return Response(200, {"id": 123, "is_bot": True})
        if name == "getChatMember":
            return Response(200, {"status": "administrator", "can_post_messages": True})
        assert name == "sendPhoto"
        if self.photo:
            raise self.photo
        return Response(200, {"message_id": 41, "chat": {"id": -10012345}})


class Client:
    def __init__(self, *, fail_file=False, stop_before_apk=False):
        self.actions = []
        self.fail_file = fail_file
        self.stop_before_apk = stop_before_apk

    async def start(self, **kwargs):
        self.actions.append("start")

    async def get_input_entity(self, target):
        return SimpleNamespace(peer_id=-10012345)

    async def upload_file(self, *args, **kwargs):
        self.actions.append("upload")
        return "handle"

    async def send_file(self, *args, **kwargs):
        self.actions.append("send")
        if self.fail_file:
            raise requests.Timeout("Never print " + SETTINGS.api_hash)
        return SimpleNamespace(id=42, peer_id=SimpleNamespace(peer_id=-10012345))

    async def disconnect(self):
        self.actions.append("disconnect")


def prepared(tmp_path):
    apk = tmp_path / "materialless-v1.9.4-abcdef0-1391.apk"
    apk.write_bytes(b"fixture APK")
    banner = tmp_path / "banner.png"
    banner.write_bytes(b"fixture banner")
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    return poster.PreparedRelease(apk, banner, apk.stat().st_size, digest,
                                  "<b>release</b>", "<b>APK</b>",
                                  REPO + "/releases/tag/v1.9.4", REPO)


def send(bundle, http, client, receipt):
    return asyncio.run(poster.publish_posts(
        SETTINGS, bundle, http=http, client=client,
        get_peer_id=lambda peer: peer.peer_id, receipt=receipt,
    ))


def create(tmp_path, bundle):
    return poster.DeliveryReceipt.create(tmp_path / "receipt.json", 504401088,
                                         bundle, SETTINGS)


def test_transient_preflight_retries_and_never_retries_send(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path, bundle)
    http = HTTP(preflight=(Response(503), Response(429, retry_after=1)))
    client = Client()
    with patch.object(poster.time, "sleep") as pause:
        assert send(bundle,http,client,receipt) == (41,42)
    assert http.actions.count("getChat") == 3
    assert http.actions.count("sendPhoto") == 1
    assert client.actions.count("send") == 1
    assert pause.call_count == 2


def test_permanent_preflight_error_is_sanitized_and_not_retried(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path, bundle)
    http = HTTP(preflight=(Response(403),))
    with pytest.raises(poster.PosterError, match="403") as error:
        send(bundle,http,Client(),receipt)
    assert SETTINGS.token not in str(error.value)
    assert http.actions == ["getChat"]
    assert json.loads(receipt.path.read_text())["stage"] == "not_sent"


def test_ambiguous_banner_failure_never_resumes(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path, bundle)
    http = HTTP(photo=requests.Timeout("Never print " + SETTINGS.token))
    client = Client()
    with pytest.raises(poster.PosterError):
        send(bundle, http, client, receipt)
    assert http.actions.count("sendPhoto") == 1
    assert "send" not in client.actions
    assert json.loads(receipt.path.read_text())["stage"] == "banner_pending"
    receipt.close()
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.resume(receipt.path, 504401088, bundle, SETTINGS,confirmed_banner_id=41)


def test_confirmed_banner_is_durable_before_apk_and_ambiguous_apk_is_never_retried(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path,bundle)
    client = Client(fail_file=True)
    with pytest.raises(poster.PosterError, match="41"):
        send(bundle, HTTP(), client, receipt)
    state = json.loads(receipt.path.read_text())
    assert state["stage"] == "apk_pending"
    assert state["banner_id"] == 41 and state["apk_id"] is None
    assert SETTINGS.token not in receipt.path.read_text() and SETTINGS.api_hash not in receipt.path.read_text()
    receipt.close()
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,confirmed_banner_id=41)


def test_confirmed_banner_only_resumes_missing_apk_from_same_receipt(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path,bundle)
    receipt.bind_peer(-10012345)
    receipt.mark("banner_pending")
    receipt.mark("banner_confirmed",banner_id=41)
    receipt.close()
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.resume(receipt.path, 99, bundle, SETTINGS,confirmed_banner_id=41)
    resumed = poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,confirmed_banner_id=41)
    http,client = HTTP(),Client()
    assert send(bundle,http,client,resumed) == (41,42)
    assert "sendPhoto" not in http.actions
    assert client.actions.count("send") == 1
    assert json.loads(receipt.path.read_text())["stage"] == "complete"
    resumed.close()
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.create(receipt.path,504401088,bundle,SETTINGS)
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,confirmed_banner_id=41)


def test_read_only_flood_wait_over_bound_is_not_retried(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path,bundle)
    http = HTTP(preflight=(Response(429, retry_after=120),))
    with patch.object(poster.time, "sleep") as pause:
        with pytest.raises(poster.PosterError, match="429"):
            send(bundle,http,Client(),receipt)
    pause.assert_not_called()
    assert http.actions == ["getChat"]


def test_read_only_timeout_can_recover_but_permission_failure_cannot_post(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path,bundle)

    class Denied(HTTP):
        def post(self, url, **kwargs):
            if url.endswith("/getChatMember"):
                self.actions.append("getChatMember")
                return Response(200, {"status": "administrator", "can_post_messages": False})
            return super().post(url, **kwargs)

    http = Denied(preflight=(requests.Timeout(SETTINGS.token),))
    client = Client()
    with patch.object(poster.time, "sleep") as pause:
        with pytest.raises(poster.PosterError, match="cannot post"):
            send(bundle,http,client,receipt)
    assert pause.call_count == 1
    assert http.actions.count("getChat") == 2
    assert "sendPhoto" not in http.actions and "upload" not in client.actions


def test_pending_checkpoint_is_written_before_each_mutation(tmp_path):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path,bundle)

    class CheckingHTTP(HTTP):
        def post(self, url, **kwargs):
            if url.endswith("/sendPhoto"):
                state = json.loads(receipt.path.read_text())
                assert state["stage"] == "banner_pending" and state["banner_id"] is None
            return super().post(url, **kwargs)

    class CheckingClient(Client):
        async def send_file(self, *args, **kwargs):
            state = json.loads(receipt.path.read_text())
            assert state["stage"] == "apk_pending" and state["banner_id"] == 41
            return await super().send_file(*args, **kwargs)

    assert send(bundle,CheckingHTTP(),CheckingClient(),receipt) == (41,42)
    assert json.loads(receipt.path.read_text())["stage"] == "complete"


def test_resume_requires_exact_workflow_release_and_peer_and_excludes_concurrent_process(tmp_path):
    bundle = prepared(tmp_path)
    receipt = poster.DeliveryReceipt.create(tmp_path/"receipt.json",504401088,bundle,SETTINGS,
                                            run_id=52826312723,run_attempt=1)
    receipt.bind_peer(-10012345)
    receipt.mark("banner_pending")
    receipt.mark("banner_confirmed",banner_id=41)
    with pytest.raises(poster.PosterError,match="locked"):
        poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,run_id=52826312723,run_attempt=1,confirmed_banner_id=41)
    receipt.close()
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,run_id=52826312723,run_attempt=2,confirmed_banner_id=41)
    wrong = poster.TelegramSettings(SETTINGS.token,SETTINGS.api_id,SETTINGS.api_hash,"@OtherChannel",None)
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,wrong,run_id=52826312723,run_attempt=1,confirmed_banner_id=41)
    resumed = poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,run_id=52826312723,run_attempt=1,confirmed_banner_id=41)
    receipt.close()  # Closing the original object twice must not release the active resume's lock.
    with pytest.raises(poster.PosterError,match="locked"):
        poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,run_id=52826312723,run_attempt=1,confirmed_banner_id=41)

    class Moved(HTTP):
        def post(self,url,**kwargs):
            if url.endswith("/getChat"):
                self.actions.append("getChat")
                return Response(200,{"id":-10076543,"type":"channel","username":"PublicChannel"})
            return super().post(url,**kwargs)

    client=Client()
    with pytest.raises(poster.PosterError,match="destination differs"):
        send(bundle,Moved(),client,resumed)
    assert "upload" not in client.actions
    resumed.close()


def test_cancelled_apk_upload_post_is_uncertain_not_retryable(tmp_path):
    bundle=prepared(tmp_path)
    receipt=create(tmp_path,bundle)

    class Cancelled(Client):
        async def send_file(self,*args,**kwargs):
            raise asyncio.CancelledError

    with pytest.raises(asyncio.CancelledError):
        send(bundle,HTTP(),Cancelled(),receipt)
    assert json.loads(receipt.path.read_text())["stage"] == "apk_pending"
    receipt.close()
    with pytest.raises(poster.PosterError):
        poster.DeliveryReceipt.resume(receipt.path,504401088,bundle,SETTINGS,confirmed_banner_id=41)


def test_checkpoint_write_failure_stops_before_any_send(tmp_path):
    bundle=prepared(tmp_path)
    receipt=create(tmp_path,bundle)
    receipt.bind_peer(-10012345)
    http,client=HTTP(),Client()
    with patch.object(poster.os,"replace",side_effect=OSError("disk full")):
        with pytest.raises(poster.PosterError,match="checkpoint"):
            send(bundle,http,client,receipt)
    assert "sendPhoto" not in http.actions and "send" not in client.actions


def test_live_beta_is_skipped_before_file_or_transport_access(tmp_path,capsys):
    with patch.object(poster,"prepare_release",side_effect=AssertionError("should not prepare")), \
         patch.object(poster,"_publish_live",side_effect=AssertionError("should not post")):
        assert poster.main([
            "--apk",str(tmp_path/"missing.apk"),"--sha256","a"*64,
            "--version","1.9.4-beta.2","--channel","beta",
            "--release-url",REPO+"/releases/tag/1.9.4-beta.2",
            "--revisions",str(tmp_path/"missing.md")],
            env={"TG_BOT_TOKEN":SETTINGS.token,"TG_API_ID":"1",
                 "TG_API_HASH":SETTINGS.api_hash,"TG_CHAT_ID":"@PublicChannel"}) == 0
    assert "Stable" in capsys.readouterr().out


def cli_args(bundle, notes):
    return ["--apk",str(bundle.apk),"--sha256",bundle.sha256,"--version","1.9.4 v1",
            "--channel","stable","--release-url",bundle.release_url,"--revisions",str(notes),
            "--published-at","2026-12-30T19:13:00Z"]


def cli_env():
    return {"TG_BOT_TOKEN":SETTINGS.token,"TG_API_ID":"1","TG_API_HASH":SETTINGS.api_hash,
            "TG_CHAT_ID":"@PublicChannel","GITHUB_ACTIONS":"true",
            "GITHUB_RUN_ID":"52826312723","GITHUB_RUN_ATTEMPT":"1"}


def test_banner_output_cannot_overwrite_existing_receipt_before_preparation(tmp_path,capsys):
    bundle=prepared(tmp_path)
    notes=tmp_path/"revisions.md"
    receipt=tmp_path/"receipt.json"
    receipt.write_text("trusted receipt")
    with patch.object(poster,"prepare_release",side_effect=AssertionError("must fail before rendering")):
        result=poster.main(cli_args(bundle,notes)+["--release-id","504401088","--receipt",str(receipt),
                            "--banner",str(receipt)],env=cli_env())
    assert result==1
    assert receipt.read_text()=="trusted receipt"


def test_stable_cli_preserves_receipt_identity_and_refuses_existing_receipt(tmp_path,capsys):
    bundle=prepared(tmp_path)
    notes=tmp_path/"revisions.md"
    receipt=tmp_path/"receipt.json"
    called=[]

    async def fake_live(settings, prepared_release, state):
        called.append(True)
        return await poster.publish_posts(settings,prepared_release,http=HTTP(),client=Client(),
                                          get_peer_id=lambda peer:peer.peer_id,receipt=state)

    args=cli_args(bundle,notes)+["--release-id","504401088","--receipt",str(receipt)]
    with patch.object(poster,"prepare_release",return_value=bundle),patch.object(poster,"_publish_live",side_effect=fake_live):
        assert poster.main(args,env=cli_env())==0
        assert poster.main(args,env=cli_env())==1
    assert called==[True]
    state=json.loads(receipt.read_text())
    assert state["run_id"]==52826312723 and state["run_attempt"]==1
    assert state["stage"]=="complete"
    output=capsys.readouterr()
    assert "Telegram release published: banner=41, APK=42." in output.out
    assert SETTINGS.token not in output.out + output.err


@pytest.mark.parametrize("returned_chat", [None, {"id": -10099999}, {"id": True}])
def test_banner_result_must_confirm_exact_chat_before_apk(tmp_path, returned_chat):
    bundle = prepared(tmp_path)
    receipt = create(tmp_path,bundle)

    class WrongDestination(HTTP):
        def post(self,url,**kwargs):
            if url.endswith("/sendPhoto"):
                self.actions.append("sendPhoto")
                result = {"message_id": 41}
                if returned_chat is not None:
                    result["chat"] = returned_chat
                return Response(200,result)
            return super().post(url,**kwargs)

    http,client = WrongDestination(),Client()
    with pytest.raises(poster.PosterError):
        send(bundle,http,client,receipt)
    assert json.loads(receipt.path.read_text())["stage"]=="banner_pending"
    assert "send" not in client.actions


@pytest.mark.parametrize("returned_peer", [None, -10099999])
def test_apk_result_must_confirm_exact_peer(tmp_path, returned_peer):
    bundle=prepared(tmp_path)
    receipt=create(tmp_path,bundle)

    class WrongDestination(Client):
        async def send_file(self,*args,**kwargs):
            self.actions.append("send")
            return SimpleNamespace(id=42, peer_id=SimpleNamespace(peer_id=returned_peer))

    client=WrongDestination()
    with pytest.raises(poster.PosterError,match="41"):
        send(bundle,HTTP(),client,receipt)
    assert json.loads(receipt.path.read_text())["stage"]=="apk_pending"
    assert client.actions.count("send")==1


def test_resume_cannot_use_ci_or_omit_operator_confirmation(tmp_path):
    bundle=prepared(tmp_path)
    notes=tmp_path/"revisions.md"
    receipt=poster.DeliveryReceipt.create(tmp_path/"receipt.json",504401088,bundle,SETTINGS,
                                            run_id=52826312723,run_attempt=1)
    receipt.bind_peer(-10012345)
    receipt.mark("banner_pending")
    receipt.mark("banner_confirmed",banner_id=41)
    receipt.close()
    args=cli_args(bundle,notes)+["--release-id","504401088","--receipt",str(receipt.path),
                                "--resume-confirmed-banner","--receipt-run-id","52826312723",
                                "--receipt-run-attempt","1"]
    local_env=cli_env()
    local_env.pop("GITHUB_ACTIONS")
    with patch.object(poster,"prepare_release",return_value=bundle), \
         patch.object(poster,"_publish_live",side_effect=AssertionError("no live delivery")):
        assert poster.main(args,env=local_env)==1
        assert poster.main(args+["--confirm-missing-apk-after-banner","99"],env=local_env)==1
        assert poster.main(args+["--confirm-missing-apk-after-banner","41"],env=cli_env())==1
    assert json.loads(receipt.path.read_text())["stage"]=="banner_confirmed"


def test_manual_cli_resume_sends_only_apk_and_refuses_same_updated_receipt(tmp_path):
    bundle=prepared(tmp_path)
    notes=tmp_path/"revisions.md"
    receipt=poster.DeliveryReceipt.create(tmp_path/"receipt.json",504401088,bundle,SETTINGS,
                                           run_id=52826312723,run_attempt=1)
    receipt.bind_peer(-10012345)
    receipt.mark("banner_pending")
    receipt.mark("banner_confirmed",banner_id=41)
    receipt.close()
    args=cli_args(bundle,notes)+["--release-id","504401088","--receipt",str(receipt.path),
                                "--resume-confirmed-banner","--receipt-run-id","52826312723",
                                "--receipt-run-attempt","1","--confirm-missing-apk-after-banner","41"]
    env=cli_env()
    env.pop("GITHUB_ACTIONS")
    http,client=HTTP(),Client()
    async def fake_live(settings,bundle,receipt):
        return await poster.publish_posts(settings,bundle,http=http,client=client,
                                          get_peer_id=lambda peer:peer.peer_id,receipt=receipt)
    with patch.object(poster,"prepare_release",return_value=bundle),patch.object(poster,"_publish_live",side_effect=fake_live):
        assert poster.main(args,env=env)==0
        assert poster.main(args,env=env)==1
    assert "sendPhoto" not in http.actions
    assert client.actions.count("send")==1
    record=json.loads(receipt.path.read_text())
    assert record["stage"]=="complete" and record["banner_id"]==41 and record["apk_id"]==42
