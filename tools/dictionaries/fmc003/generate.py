import sys
from pathlib import Path

MODEL = "FMC003"
URL = "https://wiki.teltonika-gps.com/view/FMC003_Teltonika_Data_Sending_Parameters_ID"
BASE_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = BASE_DIR.parent.parent.parent
OUTPUT = PROJECT_ROOT / "gateway/src/main/resources/device-dictionary/fmc003.json"

sys.path.insert(0, str(BASE_DIR.parent))
from common import main

if __name__ == "__main__":
    main(MODEL, URL, OUTPUT)
