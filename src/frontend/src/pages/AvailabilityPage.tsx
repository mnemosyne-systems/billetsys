/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THE ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THIS SOFTWARE IS GOVERNED BY THE TERMS OF THE AGREEMENT.
 */

import { useTranslation } from "react-i18next";
import PageHeader from "../components/layout/PageHeader";
import { AvailabilityCalendar } from "../availability/AvailabilityCalendar";
import type { SessionPageProps } from "../types/app";

export default function AvailabilityPage({ sessionState }: SessionPageProps) {
  const { t } = useTranslation();
  const role = sessionState.data?.role;

  return (
    <div className="space-y-6">
      <PageHeader title={t("Availability")} />
      <AvailabilityCalendar role={role} />
    </div>
  );
}
