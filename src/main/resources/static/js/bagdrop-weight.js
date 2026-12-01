const DEFAULT_ERROR = '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.';

const form = document.getElementById('weight-form');
const button = document.getElementById('register-button');
const weightInput = document.getElementById('weight-kg');
const message = document.getElementById('message');
const homeLink = document.querySelector('[data-home]');

// 탑승권 확인 화면에서 저장한 값 (common.js)
const bagdrop = loadBagdrop();

// 저장값 없이 바로 들어오면 탑승권 확인부터 한다
// replace: 이 화면이 방문 기록에 남지 않게 한다
if (bagdrop === null) {
    location.replace('/bagdrop/verify.html');
} else {
    setText('bag-name', bagdrop.lastName + ' ' + bagdrop.firstName);
    setText('bag-flight-no', bagdrop.flightNo);
    setText('bag-route', bagdrop.depAirport + ' → ' + bagdrop.arrAirport);
}

form.addEventListener('submit', async (event) => {
    event.preventDefault(); // 페이지가 새로고침되지 않게 한다
    hideMessage();
    setWaiting(true);

    try {
        const response = await fetch('/api/bagdrop/baggages', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            // 무게는 입력한 글자 그대로 보낸다. Number()로 바꾸면 23.50이 23.5가 되어 서버의 자릿수 검사를 거치지 않는다
            body: JSON.stringify({ boardingPassNo: bagdrop.boardingPassNo, weightKg: weightInput.value.trim() })
        });
        const body = await response.json();
        if (response.ok) {
            // 등록이 끝나면 다시 등록에 쓰일 저장값은 지우고, 태그 화면에 보여 줄 값만 남긴다 (common.js)
            clearBagdrop();
            saveBaggageTag({
                tagNo: body.tagNo,
                weightKg: body.weightKg,
                baggageAllowanceKg: body.baggageAllowanceKg,
                lastName: body.lastName,
                firstName: body.firstName,
                flightNo: body.flightNo,
                depAirport: body.depAirport,
                arrAirport: body.arrAirport
            });
            // replace: 이 화면을 방문 기록에서 빼서, 뒤로 가기로 돌아와 등록을 다시 누를 수 없게 한다
            location.replace('/bagdrop/tag.html');
            return;
        }
        // 확인한 뒤 다른 곳에서 먼저 등록한 탑승권이면, 확인 화면에서 다시 확인해 태그를 보게 한다
        // 서버 문구는 바꾸지 않고 다음 행동 안내만 덧붙인다
        if (response.status === 409 && body.code === 'BAGGAGE_ALREADY_REGISTERED') {
            showMessage(body.message + ' 처음 화면에서 탑승권을 다시 확인하면 태그를 볼 수 있습니다.');
            finishWaiting(false);
            return;
        }
        // 탑승권·예약을 찾을 수 없으면 다시 보내도 같으므로 등록 버튼을 숨긴다
        if (response.status === 404) {
            showMessage(body.message || DEFAULT_ERROR);
            finishWaiting(false);
            return;
        }
        // 400(무게 형식), 422(허용량 초과), 502·504(항공사 장애)는 저장되지 않았으므로 입력값을 두고 다시 보낼 수 있다
        showMessage(body.message || DEFAULT_ERROR);
    } catch (error) {
        // 서버에 연결할 수 없거나 응답이 JSON이 아닌 경우
        showMessage(DEFAULT_ERROR);
    }
    finishWaiting(true);
});

function setWaiting(waiting) {
    button.disabled = waiting;
    button.textContent = waiting ? '등록 중…' : '등록';
    // 링크는 disabled가 없어서, 기다리는 동안 숨겨 누르지 못하게 한다.
    // 요청 중에 화면을 떠나면 서버에서는 등록이 끝나도 이 화면의 성공 처리(태그 저장·이동)가 실행되지 않아 태그를 볼 수 없다
    homeLink.hidden = waiting;
}

// 응답 처리가 끝나면 '처음으로'를 다시 보이고, 다시 보낼 수 있을 때만 등록 버튼을 남긴다.
// 숨기기만 하면 무게 칸에서 Enter를 눌렀을 때 폼이 숨은 버튼으로 다시 제출되므로, 비활성으로도 둔다
function finishWaiting(canRetry) {
    setWaiting(false);
    button.hidden = !canRetry;
    button.disabled = !canRetry;
}

// innerHTML 대신 textContent를 사용해 값이 HTML로 실행되지 않게 한다
function setText(id, text) {
    document.getElementById(id).textContent = text;
}

function showMessage(text) {
    message.textContent = text;
    message.hidden = false;
}

function hideMessage() {
    message.textContent = '';
    message.hidden = true;
}
