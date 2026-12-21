/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { useTranslation } from "react-i18next";
import { TranslatedText } from "../i18n/TranslatedText";
import { SmartLink } from "../utils/routing";
import type { StatusPageProps } from "../types/app";
import {
  Card,
  CardHeader,
  CardTitle,
  CardContent,
} from "../components/ui/card";
import { Button } from "../components/ui/button";

export default function StatusPage({
  sessionState,
  title,
  message,
}: StatusPageProps) {
  const { t } = useTranslation();
  const homeHref = sessionState.data?.homePath || "/login";

  return (
    <Card className="w-full mt-12 bg-card">
      <CardHeader className="space-y-1">
        <CardTitle className="text-2xl font-bold">{t(title)}</CardTitle>
        <p className="text-muted-foreground">{t(message)}</p>
      </CardHeader>
      <CardContent className="flex flex-wrap gap-3">
        <Button asChild>
          <SmartLink href={homeHref}>
            <TranslatedText text="Return to app" />
          </SmartLink>
        </Button>
      </CardContent>
    </Card>
  );
}
