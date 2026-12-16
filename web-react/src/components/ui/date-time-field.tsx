type DateTimeFieldProps = {
  label: string;
  value: string;
  onChange: (value: string) => void;
};

export function DateTimeField({ label, value, onChange }: DateTimeFieldProps) {
  const [date, time = "00:00:00"] = value.split("T");
  const parts = [time.slice(0, 2), time.slice(3, 5), time.slice(6, 8) || "00"];
  function updatePart(index: number, value: string) {
    if (!/^\d{1,2}$/.test(value) || Number(value) > (index === 0 ? 23 : 59)) return;
    onChange(date + "T" + parts.map((part, current) => current === index ? value.padStart(2, "0") : part).join(":"));
  }
  return <fieldset aria-label={label}>
    <label>{label}<input type="date" value={date}
      onChange={event => onChange(event.currentTarget.value ? event.currentTarget.value + "T" + parts.join(":") : "")}/></label>
    <div style={{ display: "flex", gap: ".35rem" }}>
      {["Jam", "Menit", "Detik"].map((part, index) => <label key={part} style={{ minWidth: 0 }}>
        {part}<select aria-label={label + " " + part} value={parts[index]} disabled={!date}
          onChange={event => updatePart(index, event.currentTarget.value)}>
          {Array.from({ length: index === 0 ? 24 : 60 }, (_, number) => String(number).padStart(2, "0"))
            .map(number => <option key={number}>{number}</option>)}
        </select>
      </label>)}
    </div>
  </fieldset>;
}
