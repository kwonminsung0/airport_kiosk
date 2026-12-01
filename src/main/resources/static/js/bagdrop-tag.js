// 무게 화면(등록 성공) 또는 탑승권 확인 화면(이미 등록)이 저장한 값 (common.js)
// 태그 번호로 조회하는 API가 없으므로 서버에 다시 묻지 않고 저장값을 보여 준다
const tag = loadBaggageTag();

// 저장값 없이 바로 들어오면 탑승권 확인부터 한다
// replace: 이 화면이 방문 기록에 남지 않게 한다
if (tag === null) {
    location.replace('/bagdrop/verify.html');
} else {
    showTag();
}

function showTag() {
    setText('tag-name', tag.lastName + ' ' + tag.firstName);
    setText('tag-route', tag.depAirport + ' → ' + tag.arrAirport);
    setText('tag-flight-no', tag.flightNo);
    setText('tag-no', tag.tagNo);
    // 무게와 허용량은 등록 응답에만 있다. 이미 등록한 탑승권으로 왔으면 두 값이 없으므로 줄을 숨긴 채 둔다
    if (tag.weightKg != null && tag.baggageAllowanceKg != null) {
        setText('tag-weight', tag.weightKg + 'kg');
        setText('tag-allowance', tag.baggageAllowanceKg + 'kg');
        document.getElementById('tag-weight-line').hidden = false;
    }
    document.getElementById('tag-columns').hidden = false;
}

// innerHTML 대신 textContent를 사용해 값이 HTML로 실행되지 않게 한다
function setText(id, text) {
    document.getElementById(id).textContent = text;
}
