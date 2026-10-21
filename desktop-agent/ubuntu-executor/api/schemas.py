from pydantic import BaseModel, Field


class MousePoint(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    x: int
    y: int
    button: str = "left"


class ScrollBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    amount: int
    x: int | None = None
    y: int | None = None


class DragBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    x1: int
    y1: int
    x2: int
    y2: int


class TypeBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    text: str


class KeyBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    key: str


class HotkeyBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    keys: list[str]


class WindowBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    title: str | None = None
    process: str | None = None
    hwnd: int | None = None


class FileExistsBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    path: str


class FileListBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    directory: str
    pattern: str = "*"


class FileWaitBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    path: str | None = None
    directory: str | None = None
    pattern: str = "*"
    timeout: float = 60


class ScreenshotBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    monitor: int = 1
    format: str = "png"
    waitStable: bool = True


class BrowserGotoBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    url: str
    force: bool = False


class BrowserPrepareBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    url: str | None = None


class BrowserSelectorBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    selector: str
    text: str | None = None
    key: str | None = None
    exact: bool = False


class BrowserFluxPlantsBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    plants: str = "1000,2000,5000,5001"


class BrowserFluxWaitBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    timeout: float = 2.0


class BrowserLoginBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    username: str
    password_credential_id: str = "IPORTAL_PASSWORD"
    plant: str | None = None


class BrowserSelectBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    label: str
    option: str


class BrowserTextListBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    texts: list[str] = Field(default_factory=list)
    exact: bool = True


class BrowserJsClickBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    selector: str
    frame: str = "main"


class BrowserNearLabelBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    label: str = "每页显示"


class BrowserFrameGotoBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    frame: str = "main"
    url: str


class BrowserFetchIcordCookiesBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    username: str = "jinrong.lai"
    password_credential_id: str = "IPORTAL_PASSWORD"
    portal_url: str = "https://portal.innolight.com:50001/go/iCoRD"


class BrowserClickTextBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    text: str
    exact: bool = False


class BrowserMenuBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    parent: str
    child: str


class BrowserSwitchTabBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    url: str


class BrowserDownloadBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    text: str = ""
    directory: str | None = None
    pattern: str = "*.xlsx"
    timeout: float = 90.0
    clickOnly: bool = False
    pollOnly: bool = False


class FileOpenBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    path: str


class FileCopyBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    source: str
    dest_dir: str
    dest_name: str | None = None


class BrowserFillCredentialBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    selector: str
    credential_id: str


class AppBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    name: str
    args: list[str] = Field(default_factory=list)


class UiFindBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    name: str | None = None
    automationId: str | None = None
    controlType: str | None = None
    timeout: float = 5.0


class CredentialBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    credential_id: str


class IdsBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None


class BrowserStartBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    force: bool = False


class GenericActionBody(BaseModel):
    requestId: str | None = None
    actionId: str | None = None
    action: str = "noop"
    x: int | None = None
    y: int | None = None
    x1: int | None = None
    y1: int | None = None
    x2: int | None = None
    y2: int | None = None
    button: str = "left"
    amount: int | None = None
    text: str | None = None
    key: str | None = None
    keys: list[str] | None = None
    title: str | None = None
    process: str | None = None
    hwnd: int | None = None
    path: str | None = None
    directory: str | None = None
    pattern: str = "*"
    url: str | None = None
    selector: str | None = None
    name: str | None = None
    credential_id: str | None = None
    timeout: float | None = None
    seconds: float | None = None
