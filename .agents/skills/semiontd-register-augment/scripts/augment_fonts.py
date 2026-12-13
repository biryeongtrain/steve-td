"""Check a rendered augment title and summary. Optionally stage extended subsets."""

import argparse
from pathlib import Path
from tempfile import mkdtemp

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont


ASSETS = Path("src/main/resources/semiontd/augment-ui")


def characters(points):
    return " ".join(f"{chr(cp)}(U+{cp:04X})" for cp in sorted(points))


def build_subset(source, family, weight, points, output):
    with TTFont(source) as font:
        if font["name"].getBestFamilyName() != family or "fvar" not in font:
            raise ValueError(f"{source} 파일은 {family} 가변 글꼴이어야 합니다.")
        if missing := points.difference(font.getBestCmap()):
            raise ValueError(f"{family} 원본에도 없는 글자: {characters(missing)}")
        options = subset.Options()
        options.hinting = False
        options.layout_features = []
        subsetter = subset.Subsetter(options=options)
        subsetter.populate(unicodes=points)
        subsetter.subset(font)
        instantiateVariableFont(font, {"wght": weight}, inplace=True)
        font.save(output)
    with TTFont(output) as result:
        if "fvar" in result or result["OS/2"].usWeightClass != weight or not points.issubset(result.getBestCmap()):
            raise ValueError(f"{output.name}의 글자 또는 굵기 검증에 실패했습니다.")


def main():
    parser = argparse.ArgumentParser(description="프로젝트 루트에서 증강 이름과 수치가 반영된 요약을 검사합니다.")
    parser.add_argument("title", help="카드 이름")
    parser.add_argument("summary", help="카드에 보이는 요약")
    parser.add_argument("--sources", nargs=2, type=Path, metavar=("SANS", "SERIF"),
                        help="누락 시 Noto Sans KR, Noto Serif KR 가변 원본으로 build/에 후보를 만듭니다.")
    args = parser.parse_args()
    if not ASSETS.is_dir():
        parser.error("steve-td 프로젝트 루트에서 실행하세요.")

    # AugmentCardPackTest checks the title in the body font, too.
    fonts = [
        ("cards.ttf", "Noto Sans KR", 550, args.title + args.summary),
        ("titles.ttf", "Noto Serif KR", 800, args.title),
    ]
    required = set()
    missing_any = False
    for name, _, _, text in fonts:
        with TTFont(ASSETS / name) as current:
            existing = set(current.getBestCmap())
        rendered = {ord(c) for c in text if c not in "\n\r\t"}
        required.update(existing | rendered)
        missing = rendered - existing
        missing_any |= bool(missing)
        print(f"{name} 누락: {characters(missing) or '없음'}")
    if not missing_any:
        return 0
    if not args.sources:
        return 1

    Path("build").mkdir(exist_ok=True)
    stage = Path(mkdtemp(prefix="augment-fonts-", dir="build"))
    try:
        for source, (name, family, weight, _) in zip(args.sources, fonts):
            build_subset(source, family, weight, required, stage / name)
    except (OSError, ValueError) as error:
        parser.error(str(error))
    print(f"두 글꼴 검증 완료. 교체 후보 위치: {stage}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
